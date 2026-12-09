package com.opspilot.service;

import com.opspilot.ai.OllamaIncidentContainmentProvider;
import com.opspilot.dto.ai.IncidentContainmentAiResult;
import com.opspilot.dto.response.IncidentContainmentResponse;
import com.opspilot.dto.response.IncidentContainmentResponse.Evidence;
import com.opspilot.dto.response.IncidentContainmentResponse.Hypothesis;
import com.opspilot.dto.response.IncidentContainmentResponse.Priority;
import com.opspilot.dto.response.IncidentContainmentResponse.Recommendation;
import com.opspilot.dto.response.IncidentContainmentResponse.Summary;
import com.opspilot.dto.response.IncidentResponse;
import com.opspilot.dto.response.IncidentTicketResponse;
import com.opspilot.enums.TicketPriority;
import com.opspilot.enums.TicketStatus;
import com.opspilot.exception.AiProviderPermanentException;
import com.opspilot.exception.AiProviderTransientException;
import com.opspilot.model.IncidentContainmentAnalysis;
import com.opspilot.model.Ticket;
import com.opspilot.repository.IncidentContainmentAnalysisRepository;
import com.opspilot.repository.SimilarTicketProjection;
import com.opspilot.repository.TicketRepository;
import com.opspilot.util.Sha256;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Builds the containment view of an incident (SLA summary and priorities) and,
 * on request, asks the AI for up to three investigation actions backed by
 * evidence the user is allowed to see.
 */
@Service
public class IncidentContainmentCopilotService {

    private static final Logger log = LoggerFactory.getLogger(IncidentContainmentCopilotService.class);

    private static final Duration MAX_ANALYSIS_AGE = Duration.ofMinutes(30);

    private static final String STATUS_READY = "READY";
    private static final String STATUS_NOT_REQUESTED = "NOT_REQUESTED";
    private static final String STATUS_STALE = "STALE";
    private static final String STATUS_UNAVAILABLE = "UNAVAILABLE";

    private static final String HISTORY_UNKNOWN = "UNKNOWN";
    private static final String HISTORY_NONE = "NONE";
    private static final String HISTORY_FOUND = "FOUND";

    private static final String EVIDENCE_INCIDENT_TICKET = "INCIDENT_TICKET";
    private static final String EVIDENCE_HISTORICAL_SOLUTION = "HISTORICAL_SOLUTION";

    private static final String SLA_RISK = "RISK";
    private static final String SLA_BREACHED = "BREACHED";

    private static final int SEARCH_TICKET_LIMIT = 3;
    private static final int SEARCH_QUERY_MAX_LENGTH = 2500;
    private static final int CONTEXT_TICKET_LIMIT = 20;

    private static final int MAX_ACTIONS = 3;
    private static final int MAX_EVIDENCE_PER_ACTION = 8;
    private static final int MAX_ACTION_TITLE_LENGTH = 100;
    private static final int MAX_ACTION_TEXT_LENGTH = 300;

    private static final String UNCONFIRMED_CAUSE_NOTE = "Causa ainda não confirmada.";
    private static final String DEFAULT_HYPOTHESIS = "A causa técnica ainda não foi confirmada.";
    private static final String NO_HISTORY_CONTEXT =
            "Nenhum caso histórico semelhante autorizado foi encontrado.";

    private static final List<String> CONFIRMED_CAUSE_CLAIMS = List.of(
            "causa confirmada",
            "causa comprovada",
            "causa raiz confirmada",
            "causa raiz comprovada",
            "foi causado por",
            "foi causada por"
    );

    private static final List<String> DESTRUCTIVE_TERMS = List.of(
            "apagar ", "excluir ", "deletar ", "remover ", "reiniciar ", "desligar ",
            "executar ", "rodar ", "aplicar ", "reverter ", "desabilitar ", "configurar ",
            "drop table", "truncate table", "rm -rf", "formatar ",
            "alterar configuração", "alterar configuracao"
    );

    private final IncidentService incidentService;
    private final TicketRepository ticketRepository;
    private final IncidentContainmentPriorityService priorityService;
    private final TicketSimilarityService similarityService;
    private final OllamaIncidentContainmentProvider aiProvider;
    private final IncidentContainmentAnalysisRepository analysisRepository;
    private final ObjectMapper objectMapper;

    public IncidentContainmentCopilotService(
            IncidentService incidentService,
            TicketRepository ticketRepository,
            IncidentContainmentPriorityService priorityService,
            TicketSimilarityService similarityService,
            OllamaIncidentContainmentProvider aiProvider,
            IncidentContainmentAnalysisRepository analysisRepository,
            ObjectMapper objectMapper
    ) {
        this.incidentService = incidentService;
        this.ticketRepository = ticketRepository;
        this.priorityService = priorityService;
        this.similarityService = similarityService;
        this.aiProvider = aiProvider;
        this.analysisRepository = analysisRepository;
        this.objectMapper = objectMapper;
    }

    @Transactional(readOnly = true)
    public IncidentContainmentResponse get(
            UUID incidentId,
            UUID tenantId,
            UUID userId,
            boolean privileged
    ) {
        Snapshot snapshot = snapshot(incidentId, tenantId, userId, privileged);
        return response(snapshot, tenantId, userId, privileged);
    }

    public IncidentContainmentResponse generate(
            UUID incidentId,
            UUID tenantId,
            UUID userId,
            boolean privileged
    ) {
        Snapshot snapshot = snapshot(incidentId, tenantId, userId, privileged);
        IncidentContainmentResponse existing = response(snapshot, tenantId, userId, privileged);
        if (existing.analysisStatus().equals(STATUS_READY) || snapshot.tickets().isEmpty()) {
            return existing;
        }

        List<SimilarTicketProjection> historical;
        try {
            historical = findHistoricalSolutions(snapshot, tenantId, userId, privileged);
        } catch (AiProviderTransientException
                 | AiProviderPermanentException
                 | IllegalStateException exception) {
            log.warn("Containment evidence unavailable for incident {}: {}",
                    incidentId, exception.getMessage());
            return failed(snapshot, STATUS_UNAVAILABLE, HISTORY_UNKNOWN);
        }

        Map<UUID, Evidence> allowedEvidence = allowedEvidence(snapshot, historical);
        String historyStatus = historical.isEmpty() ? HISTORY_NONE : HISTORY_FOUND;
        try {
            List<Recommendation> recommendations = generateValidated(
                    context(snapshot, historical),
                    allowedEvidence,
                    snapshot.ticketIds()
            );
            Instant generatedAt = Instant.now();
            storeAnalysis(snapshot, tenantId, userId,
                    new CachedPlan(recommendations, historyStatus), generatedAt);

            return new IncidentContainmentResponse(
                    snapshot.now(),
                    snapshot.summary(),
                    snapshot.priorities(),
                    hypothesis(snapshot),
                    STATUS_READY,
                    generatedAt,
                    recommendations,
                    historyStatus
            );
        } catch (AiProviderTransientException
                 | AiProviderPermanentException
                 | JacksonException exception) {
            log.warn("Containment analysis unavailable for incident {}: {}",
                    incidentId, exception.getMessage());
            return failed(snapshot, STATUS_UNAVAILABLE, historyStatus);
        }
    }

    // ---- Snapshot of the incident as seen by the user ------------------------

    private Snapshot snapshot(UUID incidentId, UUID tenantId, UUID userId, boolean privileged) {
        IncidentResponse incident = incidentService.find(incidentId, tenantId, userId, privileged);
        List<UUID> ids = incident.tickets().stream()
                .map(IncidentTicketResponse::ticketId)
                .distinct()
                .toList();

        // The incident service has already limited ids to tickets visible to this actor.
        Set<UUID> allowedIds = Set.copyOf(ids);
        List<Ticket> tickets = ids.isEmpty()
                ? List.of()
                : ticketRepository.findByTenantIdAndIdIn(tenantId, ids).stream()
                        .filter(ticket -> allowedIds.contains(ticket.getId()))
                        .toList();

        Instant now = Instant.now();
        List<Priority> priorities = priorityService.prioritize(tickets, incident.severity(), now);
        Summary summary = summarize(tickets, priorities, now);
        String contextHash = Sha256.hex(contextFingerprint(incident, privileged, ids, tickets, priorities));

        return new Snapshot(incident, tickets, allowedIds, now, priorities, summary, contextHash);
    }

    private Summary summarize(List<Ticket> tickets, List<Priority> priorities, Instant now) {
        int atRisk = countBySlaState(priorities, SLA_RISK);
        int breached = countBySlaState(priorities, SLA_BREACHED);
        int unassigned = (int) priorities.stream().filter(Priority::unassigned).count();
        int critical = (int) tickets.stream()
                .filter(ticket -> ticket.getPriority() == TicketPriority.CRITICAL)
                .count();

        return new Summary(
                tickets.size(),
                atRisk,
                breached,
                unassigned,
                critical,
                nextDueDate(tickets, priorities, now)
        );
    }

    private int countBySlaState(List<Priority> priorities, String slaState) {
        return (int) priorities.stream()
                .filter(priority -> priority.slaState().equals(slaState))
                .count();
    }

    /** Earliest pending SLA deadline (first response or resolution) among active tickets. */
    private Instant nextDueDate(List<Ticket> tickets, List<Priority> priorities, Instant now) {
        Set<UUID> activeIds = priorities.stream()
                .map(Priority::ticketId)
                .collect(Collectors.toSet());

        return tickets.stream()
                .filter(ticket -> activeIds.contains(ticket.getId()))
                .flatMap(ticket -> Stream.of(
                        ticket.getFirstResponseAt() == null ? ticket.getFirstResponseDueAt() : null,
                        ticket.getResolvedAt() == null ? ticket.getResolutionDueAt() : null
                ))
                .filter(Objects::nonNull)
                .filter(due -> due.isAfter(now))
                .min(Instant::compareTo)
                .orElse(null);
    }

    /**
     * Everything that, when changed, makes a stored analysis stale. Its SHA-256
     * is compared with the hash saved alongside the analysis.
     */
    private String contextFingerprint(
            IncidentResponse incident,
            boolean privileged,
            List<UUID> ticketIds,
            List<Ticket> tickets,
            List<Priority> priorities
    ) {
        String ticketsPart = tickets.stream()
                .sorted(Comparator.comparing(Ticket::getId))
                .map(this::ticketFingerprint)
                .collect(Collectors.joining("|"));
        String prioritiesPart = priorities.stream()
                .map(priority -> priority.ticketId() + ":" + priority.slaState())
                .collect(Collectors.joining("|"));

        return incident.id() + "|" + incident.updatedAt() + "|" + privileged + "|" + ticketIds
                + "|" + ticketsPart
                + "|" + prioritiesPart;
    }

    private String ticketFingerprint(Ticket ticket) {
        Object assignee = ticket.getAssignedUser() == null ? "none" : ticket.getAssignedUser().getId();
        return ticket.getId()
                + ":" + ticket.getUpdatedAt()
                + ":" + ticket.getStatus()
                + ":" + ticket.getPriority()
                + ":" + assignee
                + ":" + ticket.getFirstResponseDueAt()
                + ":" + ticket.getResolutionDueAt();
    }

    // ---- Stored analysis ------------------------------------------------------

    private IncidentContainmentResponse response(
            Snapshot snapshot,
            UUID tenantId,
            UUID userId,
            boolean privileged
    ) {
        Optional<IncidentContainmentAnalysis> stored = analysisRepository
                .findByTenantIdAndIncidentIdAndUserId(tenantId, snapshot.incident().id(), userId);
        if (stored.isEmpty()) {
            return failed(snapshot, STATUS_NOT_REQUESTED, HISTORY_UNKNOWN);
        }

        IncidentContainmentAnalysis analysis = stored.get();
        if (isStale(analysis, snapshot)) {
            return failed(snapshot, STATUS_STALE, HISTORY_UNKNOWN);
        }

        CachedPlan plan;
        try {
            plan = objectMapper.readValue(analysis.getResultJson(), CachedPlan.class);
        } catch (JacksonException exception) {
            log.warn("Invalid cached containment analysis for incident {}", snapshot.incident().id());
            return failed(snapshot, STATUS_STALE, HISTORY_UNKNOWN);
        }

        if (plan == null
                || plan.recommendations() == null
                || !cachedEvidenceAccessible(plan, snapshot, tenantId, userId, privileged)) {
            return failed(snapshot, STATUS_STALE, HISTORY_UNKNOWN);
        }

        return new IncidentContainmentResponse(
                snapshot.now(),
                snapshot.summary(),
                snapshot.priorities(),
                hypothesis(snapshot),
                STATUS_READY,
                analysis.getGeneratedAt(),
                plan.recommendations(),
                plan.historicalEvidenceStatus()
        );
    }

    private boolean isStale(IncidentContainmentAnalysis analysis, Snapshot snapshot) {
        boolean contextChanged = !analysis.getContextHash().equals(snapshot.contextHash());
        boolean expired = analysis.getGeneratedAt().plus(MAX_ANALYSIS_AGE).isBefore(snapshot.now());
        return contextChanged || expired;
    }

    private void storeAnalysis(
            Snapshot snapshot,
            UUID tenantId,
            UUID userId,
            CachedPlan plan,
            Instant generatedAt
    ) {
        UUID incidentId = snapshot.incident().id();
        String json = objectMapper.writeValueAsString(plan);

        IncidentContainmentAnalysis analysis = analysisRepository
                .findByTenantIdAndIncidentIdAndUserId(tenantId, incidentId, userId)
                .orElseGet(() -> new IncidentContainmentAnalysis(
                        tenantId, incidentId, userId, snapshot.contextHash(), json, generatedAt));
        analysis.update(snapshot.contextHash(), json, generatedAt);
        analysisRepository.save(analysis);
    }

    /** Evidence from a cached plan must still be visible to the user who reads it. */
    private boolean cachedEvidenceAccessible(
            CachedPlan plan,
            Snapshot snapshot,
            UUID tenantId,
            UUID userId,
            boolean privileged
    ) {
        for (Recommendation recommendation : plan.recommendations()) {
            if (recommendation.evidence() == null) {
                return false;
            }
            for (Evidence evidence : recommendation.evidence()) {
                if (!evidenceAccessible(evidence, snapshot, tenantId, userId, privileged)) {
                    return false;
                }
            }
        }
        return true;
    }

    private boolean evidenceAccessible(
            Evidence evidence,
            Snapshot snapshot,
            UUID tenantId,
            UUID userId,
            boolean privileged
    ) {
        if (evidence == null || evidence.ticketId() == null || evidence.kind() == null) {
            return false;
        }
        return switch (evidence.kind()) {
            case EVIDENCE_INCIDENT_TICKET -> snapshot.ticketIds().contains(evidence.ticketId());
            case EVIDENCE_HISTORICAL_SOLUTION ->
                    historicalTicketAccessible(evidence.ticketId(), tenantId, userId, privileged);
            default -> false;
        };
    }

    // ---- Historical evidence (RAG) --------------------------------------------

    private List<SimilarTicketProjection> findHistoricalSolutions(
            Snapshot snapshot,
            UUID tenantId,
            UUID userId,
            boolean privileged
    ) {
        String query = snapshot.incident().description() + "\n"
                + searchTickets(snapshot).stream()
                        .map(ticket -> ticket.getTitle() + " " + ticket.getDescription())
                        .collect(Collectors.joining("\n"));

        return similarityService
                .findSimilarTickets(tenantId, snapshot.incident().title(),
                        limit(query, SEARCH_QUERY_MAX_LENGTH))
                .stream()
                .filter(item -> item.getTicketId() != null
                        && !snapshot.ticketIds().contains(item.getTicketId()))
                .filter(item -> item.getResolutionDescription() != null
                        && !item.getResolutionDescription().isBlank())
                .filter(item -> historicalTicketAccessible(
                        item.getTicketId(), tenantId, userId, privileged))
                .toList();
    }

    /** The highest-priority tickets, or the first ones when none is active. */
    private List<Ticket> searchTickets(Snapshot snapshot) {
        if (snapshot.priorities().isEmpty()) {
            return snapshot.tickets().stream().limit(SEARCH_TICKET_LIMIT).toList();
        }

        Map<UUID, Ticket> ticketsById = snapshot.tickets().stream()
                .collect(Collectors.toMap(Ticket::getId, Function.identity()));
        return snapshot.priorities().stream()
                .limit(SEARCH_TICKET_LIMIT)
                .map(priority -> ticketsById.get(priority.ticketId()))
                .filter(Objects::nonNull)
                .toList();
    }

    private boolean historicalTicketAccessible(
            UUID ticketId,
            UUID tenantId,
            UUID userId,
            boolean privileged
    ) {
        Optional<Ticket> ticket = privileged
                ? ticketRepository.findByIdAndTenantId(ticketId, tenantId)
                : ticketRepository.findAgentAccessibleById(ticketId, tenantId, userId);

        return ticket
                .filter(candidate -> candidate.getStatus() == TicketStatus.RESOLVED
                        || candidate.getStatus() == TicketStatus.CLOSED)
                .filter(candidate -> isNotBlank(candidate.getResolutionDescription()))
                .isPresent();
    }

    private Map<UUID, Evidence> allowedEvidence(
            Snapshot snapshot,
            List<SimilarTicketProjection> historical
    ) {
        Map<UUID, Evidence> allowed = new LinkedHashMap<>();
        snapshot.tickets().forEach(ticket -> allowed.put(
                ticket.getId(),
                new Evidence(ticket.getId(), ticket.getTitle(), EVIDENCE_INCIDENT_TICKET, null)
        ));
        historical.forEach(item -> allowed.put(
                item.getTicketId(),
                new Evidence(item.getTicketId(), item.getTitle(),
                        EVIDENCE_HISTORICAL_SOLUTION, item.getSimilarity())
        ));
        return allowed;
    }

    // ---- AI generation and validation -----------------------------------------

    private List<Recommendation> generateValidated(
            String factualContext,
            Map<UUID, Evidence> allowedEvidence,
            Set<UUID> currentTicketIds
    ) {
        IncidentContainmentAiResult first = aiProvider.generate(factualContext);
        try {
            return validate(first, allowedEvidence, currentTicketIds);
        } catch (AiProviderPermanentException invalidFirstResponse) {
            // Small local models occasionally violate the JSON contract. Retry only
            // invalid content, never provider outages or an already valid result.
            IncidentContainmentAiResult second = aiProvider.generate(factualContext);
            return validate(second, allowedEvidence, currentTicketIds);
        }
    }

    private List<Recommendation> validate(
            IncidentContainmentAiResult result,
            Map<UUID, Evidence> allowedEvidence,
            Set<UUID> currentTicketIds
    ) {
        if (result == null
                || result.actions() == null
                || result.actions().isEmpty()
                || result.actions().size() > MAX_ACTIONS) {
            throw new AiProviderPermanentException("Invalid number of incident actions");
        }

        List<Recommendation> recommendations = new ArrayList<>();
        for (IncidentContainmentAiResult.Action action : result.actions()) {
            if (!isAcceptable(action, allowedEvidence, currentTicketIds)) {
                throw new AiProviderPermanentException("Invalid or unsupported incident action");
            }

            List<Evidence> evidence = action.evidenceTicketIds().stream()
                    .distinct()
                    .map(allowedEvidence::get)
                    .toList();
            recommendations.add(new Recommendation(
                    action.title().trim(),
                    action.description().trim(),
                    action.reason().trim(),
                    UNCONFIRMED_CAUSE_NOTE,
                    evidence
            ));
        }
        return recommendations;
    }

    /**
     * An action is accepted when its texts fit the limits, it cites only allowed
     * evidence (at least one current ticket), and it neither suggests a
     * destructive operation nor claims a confirmed root cause.
     */
    private boolean isAcceptable(
            IncidentContainmentAiResult.Action action,
            Map<UUID, Evidence> allowedEvidence,
            Set<UUID> currentTicketIds
    ) {
        if (action == null
                || !hasValidLength(action.title(), MAX_ACTION_TITLE_LENGTH)
                || !hasValidLength(action.description(), MAX_ACTION_TEXT_LENGTH)
                || !hasValidLength(action.reason(), MAX_ACTION_TEXT_LENGTH)) {
            return false;
        }

        List<UUID> evidenceIds = action.evidenceTicketIds();
        if (evidenceIds == null
                || evidenceIds.isEmpty()
                || evidenceIds.size() > MAX_EVIDENCE_PER_ACTION
                || evidenceIds.stream().anyMatch(Objects::isNull)
                || evidenceIds.stream().noneMatch(currentTicketIds::contains)
                || !allowedEvidence.keySet().containsAll(evidenceIds)) {
            return false;
        }

        String text = (action.title() + " " + action.description()).toLowerCase(Locale.ROOT);
        return !containsAny(text, DESTRUCTIVE_TERMS) && !containsAny(text, CONFIRMED_CAUSE_CLAIMS);
    }

    private boolean hasValidLength(String text, int maxLength) {
        return isNotBlank(text) && text.length() <= maxLength;
    }

    private boolean containsAny(String lowerCaseText, List<String> terms) {
        return terms.stream().anyMatch(lowerCaseText::contains);
    }

    // ---- Prompt context ---------------------------------------------------------

    private String context(Snapshot snapshot, List<SimilarTicketProjection> historical) {
        String currentTickets = snapshot.tickets().stream()
                .limit(CONTEXT_TICKET_LIMIT)
                .map(ticket -> "ID=" + ticket.getId()
                        + "; título=" + limit(ticket.getTitle(), 160)
                        + "; descrição=" + limit(ticket.getDescription(), 550)
                        + "; status=" + ticket.getStatus()
                        + "; prioridade=" + ticket.getPriority())
                .collect(Collectors.joining("\n"));

        String priorities = snapshot.priorities().stream()
                .limit(CONTEXT_TICKET_LIMIT)
                .map(priority -> "ID=" + priority.ticketId()
                        + "; SLA=" + priority.slaState()
                        + "; vencimento=" + priority.dueAt()
                        + "; responsável ausente=" + priority.unassigned()
                        + "; motivo=" + priority.reason())
                .collect(Collectors.joining("\n"));

        String history = historical.isEmpty()
                ? NO_HISTORY_CONTEXT
                : historical.stream()
                        .map(item -> "ID=" + item.getTicketId()
                                + "; título=" + limit(item.getTitle(), 160)
                                + "; sintomas anteriores=" + limit(item.getDescription(), 350)
                                + "; solução anterior=" + limit(item.getResolutionDescription(), 500)
                                + "; similaridade=" + item.getSimilarity())
                        .collect(Collectors.joining("\n"));

        IncidentResponse incident = snapshot.incident();
        return "Incidente=" + incident.id()
                + "; título=" + limit(incident.title(), 200)
                + "; descrição=" + limit(incident.description(), 1000)
                + "; severidade=" + incident.severity()
                + "\nTickets atuais:\n" + currentTickets
                + "\nPrioridades calculadas pelo sistema:\n" + priorities
                + "\nCasos históricos recuperados:\n" + history;
    }

    /**
     * Collapses whitespace, neutralizes angle brackets (so user text cannot
     * imitate prompt markup) and truncates.
     */
    private String limit(String text, int maxLength) {
        if (text == null) {
            return "";
        }
        String oneLine = text.replaceAll("\\s+", " ")
                .replace('<', '‹')
                .replace('>', '›');
        return oneLine.substring(0, Math.min(oneLine.length(), maxLength));
    }

    // ---- Responses --------------------------------------------------------------

    private IncidentContainmentResponse failed(Snapshot snapshot, String status, String historyStatus) {
        return new IncidentContainmentResponse(
                snapshot.now(),
                snapshot.summary(),
                snapshot.priorities(),
                hypothesis(snapshot),
                status,
                null,
                List.of(),
                historyStatus
        );
    }

    private Hypothesis hypothesis(Snapshot snapshot) {
        String explanation = snapshot.incident().correlationExplanation();
        return new Hypothesis(
                "UNCONFIRMED",
                isNotBlank(explanation) ? explanation : DEFAULT_HYPOTHESIS
        );
    }

    private static boolean isNotBlank(String text) {
        return text != null && !text.isBlank();
    }

    private record CachedPlan(
            List<Recommendation> recommendations,
            String historicalEvidenceStatus
    ) {
    }

    private record Snapshot(
            IncidentResponse incident,
            List<Ticket> tickets,
            Set<UUID> ticketIds,
            Instant now,
            List<Priority> priorities,
            Summary summary,
            String contextHash
    ) {
    }
}
