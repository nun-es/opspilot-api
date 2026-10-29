package com.opspilot.service;

import com.opspilot.ai.OllamaIncidentContainmentProvider;
import com.opspilot.dto.ai.IncidentContainmentAiResult;
import com.opspilot.dto.response.IncidentContainmentResponse;
import com.opspilot.dto.response.IncidentResponse;
import com.opspilot.exception.AiProviderPermanentException;
import com.opspilot.exception.AiProviderTransientException;
import com.opspilot.enums.TicketStatus;
import com.opspilot.model.IncidentContainmentAnalysis;
import com.opspilot.model.Ticket;
import com.opspilot.repository.IncidentContainmentAnalysisRepository;
import com.opspilot.repository.SimilarTicketProjection;
import com.opspilot.repository.TicketRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class IncidentContainmentCopilotService {
    private static final Logger log = LoggerFactory.getLogger(IncidentContainmentCopilotService.class);
    private static final Duration MAX_ANALYSIS_AGE = Duration.ofMinutes(30);
    private final IncidentService incidentService;
    private final TicketRepository ticketRepository;
    private final IncidentContainmentPriorityService priorityService;
    private final TicketSimilarityService similarityService;
    private final OllamaIncidentContainmentProvider aiProvider;
    private final IncidentContainmentAnalysisRepository analysisRepository;
    private final ObjectMapper objectMapper;

    public IncidentContainmentCopilotService(IncidentService incidentService, TicketRepository ticketRepository,
            IncidentContainmentPriorityService priorityService, TicketSimilarityService similarityService,
            OllamaIncidentContainmentProvider aiProvider, IncidentContainmentAnalysisRepository analysisRepository,
            ObjectMapper objectMapper) {
        this.incidentService = incidentService; this.ticketRepository = ticketRepository;
        this.priorityService = priorityService; this.similarityService = similarityService;
        this.aiProvider = aiProvider; this.analysisRepository = analysisRepository; this.objectMapper = objectMapper;
    }

    @Transactional(readOnly = true)
    public IncidentContainmentResponse get(UUID incidentId, UUID tenantId, UUID userId, boolean privileged) {
        Snapshot snapshot = snapshot(incidentId, tenantId, userId, privileged);
        return response(snapshot, tenantId, userId, privileged);
    }

    public IncidentContainmentResponse generate(UUID incidentId, UUID tenantId, UUID userId, boolean privileged) {
        Snapshot snapshot = snapshot(incidentId, tenantId, userId, privileged);
        IncidentContainmentResponse existing = response(snapshot, tenantId, userId, privileged);
        if (existing.analysisStatus().equals("READY") || snapshot.tickets().isEmpty()) return existing;

        List<SimilarTicketProjection> historical;
        try {
            Map<UUID, Ticket> byId = snapshot.tickets().stream().collect(Collectors.toMap(Ticket::getId, t -> t));
            List<Ticket> searchTickets = snapshot.priorities().isEmpty() ? snapshot.tickets().stream().limit(3).toList()
                    : snapshot.priorities().stream().limit(3).map(p -> byId.get(p.ticketId())).filter(Objects::nonNull).toList();
            String query = snapshot.incident().description() + "\n" + searchTickets.stream()
                    .map(t -> t.getTitle() + " " + t.getDescription()).collect(Collectors.joining("\n"));
            historical = similarityService.findSimilarTickets(tenantId, snapshot.incident().title(), limit(query, 2500)).stream()
                    .filter(item -> item.getTicketId() != null && !snapshot.ticketIds().contains(item.getTicketId()))
                    .filter(item -> item.getResolutionDescription() != null && !item.getResolutionDescription().isBlank())
                    .filter(item -> historicalTicketAccessible(item.getTicketId(), tenantId, userId, privileged))
                    .toList();
        } catch (AiProviderTransientException | AiProviderPermanentException | IllegalStateException exception) {
            log.warn("Containment evidence unavailable for incident {}: {}", incidentId, exception.getMessage());
            return failed(snapshot, "UNAVAILABLE", "UNKNOWN");
        }

        Map<UUID, IncidentContainmentResponse.Evidence> allowed = new LinkedHashMap<>();
        snapshot.tickets().forEach(t -> allowed.put(t.getId(),
                new IncidentContainmentResponse.Evidence(t.getId(), t.getTitle(), "INCIDENT_TICKET", null)));
        historical.forEach(t -> allowed.put(t.getTicketId(),
                new IncidentContainmentResponse.Evidence(t.getTicketId(), t.getTitle(), "HISTORICAL_SOLUTION", t.getSimilarity())));
        String historyStatus = historical.isEmpty() ? "NONE" : "FOUND";
        try {
            List<IncidentContainmentResponse.Recommendation> recommendations = generateValidated(
                    context(snapshot, historical), allowed, snapshot.ticketIds());
            Instant now = Instant.now();
            CachedPlan plan = new CachedPlan(recommendations, historyStatus);
            String json = objectMapper.writeValueAsString(plan);
            IncidentContainmentAnalysis analysis = analysisRepository.findByTenantIdAndIncidentIdAndUserId(tenantId, incidentId, userId)
                    .orElseGet(() -> new IncidentContainmentAnalysis(tenantId, incidentId, userId, snapshot.contextHash(), json, now));
            analysis.update(snapshot.contextHash(), json, now);
            analysisRepository.save(analysis);
            return new IncidentContainmentResponse(snapshot.now(), snapshot.summary(), snapshot.priorities(), hypothesis(snapshot),
                    "READY", now, recommendations, historyStatus);
        } catch (AiProviderTransientException | AiProviderPermanentException | JacksonException exception) {
            log.warn("Containment analysis unavailable for incident {}: {}", incidentId, exception.getMessage());
            return failed(snapshot, "UNAVAILABLE", historyStatus);
        }
    }

    private Snapshot snapshot(UUID incidentId, UUID tenantId, UUID userId, boolean privileged) {
        IncidentResponse incident = incidentService.find(incidentId, tenantId, userId, privileged);
        List<UUID> ids = incident.tickets().stream().map(t -> t.ticketId()).distinct().toList();
        List<Ticket> tickets = ids.isEmpty() ? List.of() : ticketRepository.findByTenantIdAndIdIn(tenantId, ids);
        // The incident service has already limited ids to tickets visible to this actor.
        Set<UUID> allowedIds = Set.copyOf(ids);
        tickets = tickets.stream().filter(t -> allowedIds.contains(t.getId())).toList();
        Instant now = Instant.now();
        List<IncidentContainmentResponse.Priority> priorities = priorityService.prioritize(tickets, incident.severity(), now);
        int atRisk = (int) priorities.stream().filter(p -> p.slaState().equals("RISK")).count();
        int breached = (int) priorities.stream().filter(p -> p.slaState().equals("BREACHED")).count();
        int unassigned = (int) priorities.stream().filter(IncidentContainmentResponse.Priority::unassigned).count();
        int critical = (int) tickets.stream().filter(t -> t.getPriority() == com.opspilot.enums.TicketPriority.CRITICAL).count();
        Set<UUID> activeIds = priorities.stream().map(IncidentContainmentResponse.Priority::ticketId).collect(Collectors.toSet());
        Instant nextDue = tickets.stream().filter(t -> activeIds.contains(t.getId()))
                .flatMap(t -> java.util.stream.Stream.of(
                        t.getFirstResponseAt() == null ? t.getFirstResponseDueAt() : null,
                        t.getResolvedAt() == null ? t.getResolutionDueAt() : null))
                .filter(Objects::nonNull).filter(due -> due.isAfter(now)).min(Instant::compareTo).orElse(null);
        IncidentContainmentResponse.Summary summary = new IncidentContainmentResponse.Summary(
                tickets.size(), atRisk, breached, unassigned, critical, nextDue);
        String source = incident.id() + "|" + incident.updatedAt() + "|" + privileged + "|" + ids + "|"
                + tickets.stream().sorted(Comparator.comparing(Ticket::getId)).map(t -> t.getId() + ":" + t.getUpdatedAt()
                        + ":" + t.getStatus() + ":" + t.getPriority() + ":" + (t.getAssignedUser() == null ? "none" : t.getAssignedUser().getId())
                        + ":" + t.getFirstResponseDueAt() + ":" + t.getResolutionDueAt()).collect(Collectors.joining("|"))
                + "|" + priorities.stream().map(p -> p.ticketId() + ":" + p.slaState()).collect(Collectors.joining("|"));
        return new Snapshot(incident, tickets, Set.copyOf(ids), now, priorities, summary, sha256(source));
    }

    private IncidentContainmentResponse response(Snapshot snapshot, UUID tenantId, UUID userId, boolean privileged) {
        Optional<IncidentContainmentAnalysis> stored = analysisRepository.findByTenantIdAndIncidentIdAndUserId(
                tenantId, snapshot.incident().id(), userId);
        if (stored.isEmpty()) return failed(snapshot, "NOT_REQUESTED", "UNKNOWN");
        IncidentContainmentAnalysis analysis = stored.get();
        if (!analysis.getContextHash().equals(snapshot.contextHash())
                || analysis.getGeneratedAt().plus(MAX_ANALYSIS_AGE).isBefore(snapshot.now()))
            return failed(snapshot, "STALE", "UNKNOWN");
        try {
            CachedPlan plan = objectMapper.readValue(analysis.getResultJson(), CachedPlan.class);
            if (plan == null || plan.recommendations() == null || !cachedEvidenceAccessible(plan, snapshot, tenantId, userId, privileged))
                return failed(snapshot, "STALE", "UNKNOWN");
            return new IncidentContainmentResponse(snapshot.now(), snapshot.summary(), snapshot.priorities(), hypothesis(snapshot),
                    "READY", analysis.getGeneratedAt(), plan.recommendations(), plan.historicalEvidenceStatus());
        } catch (JacksonException exception) {
            log.warn("Invalid cached containment analysis for incident {}", snapshot.incident().id());
            return failed(snapshot, "STALE", "UNKNOWN");
        }
    }

    private boolean cachedEvidenceAccessible(CachedPlan plan, Snapshot snapshot, UUID tenantId, UUID userId, boolean privileged) {
        for (IncidentContainmentResponse.Recommendation recommendation : plan.recommendations()) {
            if (recommendation.evidence() == null) return false;
            for (IncidentContainmentResponse.Evidence evidence : recommendation.evidence()) {
                if (evidence == null || evidence.ticketId() == null || evidence.kind() == null) return false;
                if (evidence.kind().equals("INCIDENT_TICKET") && !snapshot.ticketIds().contains(evidence.ticketId())) return false;
                if (!evidence.kind().equals("INCIDENT_TICKET") && !evidence.kind().equals("HISTORICAL_SOLUTION")) return false;
                if (evidence.kind().equals("HISTORICAL_SOLUTION")
                        && !historicalTicketAccessible(evidence.ticketId(), tenantId, userId, privileged)) return false;
            }
        }
        return true;
    }

    private List<IncidentContainmentResponse.Recommendation> validate(IncidentContainmentAiResult result,
            Map<UUID, IncidentContainmentResponse.Evidence> allowed, Set<UUID> currentIds) {
        if (result == null || result.actions() == null || result.actions().isEmpty() || result.actions().size() > 3)
            throw new AiProviderPermanentException("Invalid number of incident actions");
        List<IncidentContainmentResponse.Recommendation> recommendations = new ArrayList<>();
        for (IncidentContainmentAiResult.Action action : result.actions()) {
            if (action == null || !valid(action.title(), 100) || !valid(action.description(), 300)
                    || !valid(action.reason(), 300)
                    || action.evidenceTicketIds() == null || action.evidenceTicketIds().isEmpty()
                    || action.evidenceTicketIds().size() > 8 || action.evidenceTicketIds().stream().anyMatch(Objects::isNull)
                    || action.evidenceTicketIds().stream().noneMatch(currentIds::contains)
                    || action.evidenceTicketIds().stream().anyMatch(id -> !allowed.containsKey(id))
                    || destructive(action.title() + " " + action.description())
                    || assertsConfirmedCause(action.title() + " " + action.description()))
                throw new AiProviderPermanentException("Invalid or unsupported incident action");
            List<IncidentContainmentResponse.Evidence> evidence = action.evidenceTicketIds().stream().distinct()
                    .map(allowed::get).toList();
            recommendations.add(new IncidentContainmentResponse.Recommendation(action.title().trim(), action.description().trim(),
                    action.reason().trim(), "Causa ainda não confirmada.", evidence));
        }
        return recommendations;
    }
    private List<IncidentContainmentResponse.Recommendation> generateValidated(String factualContext,
            Map<UUID, IncidentContainmentResponse.Evidence> allowed, Set<UUID> currentIds) {
        IncidentContainmentAiResult first = aiProvider.generate(factualContext);
        try {
            return validate(first, allowed, currentIds);
        } catch (AiProviderPermanentException invalidFirstResponse) {
            // Small local models occasionally violate the JSON contract. Retry only invalid content,
            // never provider outages or an already valid result.
            IncidentContainmentAiResult second = aiProvider.generate(factualContext);
            return validate(second, allowed, currentIds);
        }
    }
    private boolean valid(String text, int max) { return text != null && !text.isBlank() && text.length() <= max; }
    private boolean assertsConfirmedCause(String text) {
        String lower = text.toLowerCase(Locale.ROOT);
        return List.of("causa confirmada", "causa comprovada", "causa raiz confirmada", "causa raiz comprovada",
                "foi causado por", "foi causada por").stream().anyMatch(lower::contains);
    }
    private boolean historicalTicketAccessible(UUID ticketId, UUID tenantId, UUID userId, boolean privileged) {
        Optional<Ticket> ticket = privileged ? ticketRepository.findByIdAndTenantId(ticketId, tenantId)
                : ticketRepository.findAgentAccessibleById(ticketId, tenantId, userId);
        return ticket.filter(t -> (t.getStatus() == TicketStatus.RESOLVED || t.getStatus() == TicketStatus.CLOSED)
                && t.getResolutionDescription() != null && !t.getResolutionDescription().isBlank()).isPresent();
    }
    private boolean destructive(String text) {
        String lower = text.toLowerCase(Locale.ROOT);
        return List.of("apagar ", "excluir ", "deletar ", "remover ", "reiniciar ", "desligar ",
                "executar ", "rodar ", "aplicar ", "reverter ", "desabilitar ", "configurar ",
                "drop table", "truncate table", "rm -rf", "formatar ", "alterar configuração", "alterar configuracao")
                .stream().anyMatch(lower::contains);
    }

    private String context(Snapshot snapshot, List<SimilarTicketProjection> historical) {
        String current = snapshot.tickets().stream().limit(20).map(t -> "ID=" + t.getId() + "; título=" + limit(t.getTitle(), 160)
                + "; descrição=" + limit(t.getDescription(), 550) + "; status=" + t.getStatus() + "; prioridade=" + t.getPriority())
                .collect(Collectors.joining("\n"));
        String priorities = snapshot.priorities().stream().limit(20).map(p -> "ID=" + p.ticketId() + "; SLA=" + p.slaState()
                + "; vencimento=" + p.dueAt() + "; responsável ausente=" + p.unassigned() + "; motivo=" + p.reason())
                .collect(Collectors.joining("\n"));
        String history = historical.isEmpty() ? "Nenhum caso histórico semelhante autorizado foi encontrado."
                : historical.stream().map(t -> "ID=" + t.getTicketId() + "; título=" + limit(t.getTitle(), 160)
                + "; sintomas anteriores=" + limit(t.getDescription(), 350)
                + "; solução anterior=" + limit(t.getResolutionDescription(), 500) + "; similaridade=" + t.getSimilarity())
                .collect(Collectors.joining("\n"));
        return "Incidente=" + snapshot.incident().id() + "; título=" + limit(snapshot.incident().title(), 200)
                + "; descrição=" + limit(snapshot.incident().description(), 1000) + "; severidade=" + snapshot.incident().severity()
                + "\nTickets atuais:\n" + current + "\nPrioridades calculadas pelo sistema:\n" + priorities
                + "\nCasos históricos recuperados:\n" + history;
    }
    private String limit(String text, int max) {
        if (text == null) return "";
        String oneLine = text.replaceAll("\\s+", " ").replace('<', '‹').replace('>', '›');
        return oneLine.substring(0, Math.min(oneLine.length(), max));
    }
    private String sha256(String text) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8))); }
        catch (NoSuchAlgorithmException exception) { throw new IllegalStateException(exception); }
    }
    private IncidentContainmentResponse failed(Snapshot snapshot, String status, String historyStatus) {
        return new IncidentContainmentResponse(snapshot.now(), snapshot.summary(), snapshot.priorities(), hypothesis(snapshot),
                status, null, List.of(), historyStatus);
    }
    private IncidentContainmentResponse.Hypothesis hypothesis(Snapshot snapshot) {
        String explanation = snapshot.incident().correlationExplanation();
        return new IncidentContainmentResponse.Hypothesis("UNCONFIRMED",
                explanation == null || explanation.isBlank() ? "A causa técnica ainda não foi confirmada."
                        : explanation);
    }
    private record CachedPlan(List<IncidentContainmentResponse.Recommendation> recommendations,
                              String historicalEvidenceStatus) {}
    private record Snapshot(IncidentResponse incident, List<Ticket> tickets, Set<UUID> ticketIds, Instant now,
                            List<IncidentContainmentResponse.Priority> priorities,
                            IncidentContainmentResponse.Summary summary, String contextHash) {}
}
