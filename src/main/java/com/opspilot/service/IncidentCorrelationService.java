package com.opspilot.service;

import com.opspilot.ai.OllamaEmbeddingProvider;
import com.opspilot.enums.IncidentAssociationSource;
import com.opspilot.enums.IncidentStatus;
import com.opspilot.enums.TicketStatus;
import com.opspilot.exception.TicketNotFoundException;
import com.opspilot.model.Incident;
import com.opspilot.model.IncidentHistory;
import com.opspilot.model.IncidentTicket;
import com.opspilot.model.Ticket;
import com.opspilot.model.TicketActiveEmbedding;
import com.opspilot.repository.ActiveSimilarTicketProjection;
import com.opspilot.repository.IncidentHistoryRepository;
import com.opspilot.repository.IncidentRepository;
import com.opspilot.repository.IncidentTicketRepository;
import com.opspilot.repository.TicketActiveEmbeddingRepository;
import com.opspilot.repository.TicketRepository;
import com.opspilot.util.EmbeddingVectors;
import com.opspilot.util.Sha256;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.Instant;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Groups active tickets that describe the same failure into suggested
 * incidents. Grouping uses vector similarity, a time window and, optionally,
 * the same managed service.
 */
@Service
@RequiredArgsConstructor
public class IncidentCorrelationService {

    private static final Set<TicketStatus> ACTIVE_STATUSES = EnumSet.of(
            TicketStatus.OPEN,
            TicketStatus.ASSIGNED,
            TicketStatus.IN_PROGRESS,
            TicketStatus.WAITING_FOR_CUSTOMER
    );

    private static final String SERVICE_NAME_IN_EMBEDDING_WHEN_UNKNOWN = "Não informado";
    private static final String SERVICE_NAME_IN_INCIDENT_WHEN_UNKNOWN = "serviço não identificado";
    private static final String SUGGESTION_DESCRIPTION =
            "Foram detectados tickets ativos com descrições semanticamente próximas "
                    + "no mesmo intervalo operacional.";

    private static final double SOURCE_TICKET_SIMILARITY = 1.0;

    private final TicketRepository ticketRepository;
    private final TicketActiveEmbeddingRepository embeddingRepository;
    private final IncidentRepository incidentRepository;
    private final IncidentTicketRepository incidentTicketRepository;
    private final IncidentHistoryRepository historyRepository;
    private final OllamaEmbeddingProvider embeddingProvider;
    private final IncidentRealtimeService realtimeService;
    private final TransactionTemplate transactionTemplate;

    @Value("${app.incidents.correlation.min-similarity:0.80}")
    private double minSimilarity;

    @Value("${app.incidents.correlation.minimum-tickets:3}")
    private int minimumTickets;

    @Value("${app.incidents.correlation.window-hours:24}")
    private long windowHours;

    @Value("${app.incidents.correlation.max-candidates:20}")
    private int maxCandidates;

    @Value("${app.incidents.correlation.require-same-service:true}")
    private boolean requireSameService;

    @PostConstruct
    void validateConfiguration() {
        if (!Double.isFinite(minSimilarity) || minSimilarity < 0 || minSimilarity > 1) {
            throw new IllegalArgumentException(
                    "Incident minimum similarity must be between 0 and 1");
        }
        if (minimumTickets < 2) {
            throw new IllegalArgumentException(
                    "Incident minimum tickets must be at least 2");
        }
        if (windowHours < 1) {
            throw new IllegalArgumentException("Incident window must be positive");
        }
        if (maxCandidates < minimumTickets - 1) {
            throw new IllegalArgumentException("Incident max candidates is too small");
        }
    }

    /**
     * Idempotently indexes an active ticket and applies the deterministic
     * grouping rules.
     *
     * <p>The embedding provider is called with no transaction open, so neither
     * the ticket row lock nor the tenant lock is held while waiting for the
     * model:
     * <ol>
     *     <li>a short read decides whether a new embedding is needed;</li>
     *     <li>the embedding is generated outside any transaction;</li>
     *     <li>a short transaction takes the locks, stores the embedding and
     *     groups the tickets.</li>
     * </ol>
     */
    public void process(UUID tenantId, UUID ticketId) {
        CorrelationPlan plan = transactionTemplate.execute(status -> plan(tenantId, ticketId));

        float[] generatedEmbedding = plan.needsEmbedding()
                ? EmbeddingVectors.fromProviderValues(
                        embeddingProvider.generateEmbedding(plan.content()))
                : null;

        transactionTemplate.executeWithoutResult(
                status -> correlate(tenantId, ticketId, plan, generatedEmbedding));
    }

    private CorrelationPlan plan(UUID tenantId, UUID ticketId) {
        Ticket ticket = ticketRepository.findByIdAndTenantId(ticketId, tenantId)
                .orElseThrow(TicketNotFoundException::new);
        if (!ACTIVE_STATUSES.contains(ticket.getStatus())) {
            return CorrelationPlan.INACTIVE;
        }

        String content = embeddingContent(ticket);
        String contentHash = Sha256.hex(content);
        String model = embeddingProvider.modelName();
        float[] storedEmbedding = embeddingRepository.findByTenantIdAndTicketId(tenantId, ticketId)
                .filter(stored -> isUpToDate(stored, contentHash, model))
                .map(TicketActiveEmbedding::getEmbedding)
                .orElse(null);

        return new CorrelationPlan(true, content, contentHash, model, storedEmbedding);
    }

    private void correlate(
            UUID tenantId,
            UUID ticketId,
            CorrelationPlan plan,
            float[] generatedEmbedding
    ) {
        Ticket ticket = ticketRepository.findForEmbeddingByIdAndTenant_Id(ticketId, tenantId)
                .orElseThrow(TicketNotFoundException::new);

        // Serializes correlation decisions inside one tenant.
        // Different tenants remain fully parallel.
        incidentRepository.lockTenant(tenantId);

        if (!ACTIVE_STATUSES.contains(ticket.getStatus())) {
            forgetInactiveTicket(tenantId, ticketId);
            return;
        }
        if (!plan.active()) {
            // Reactivated after the plan was made. The change that reactivated
            // it requested its own correlation, which will index it.
            return;
        }

        float[] vector = generatedEmbedding != null ? generatedEmbedding : plan.storedEmbedding();
        if (generatedEmbedding != null) {
            storeEmbedding(ticket, tenantId, generatedEmbedding, plan);
        }

        List<ActiveSimilarTicketProjection> related =
                findRelatedActiveTickets(ticket, tenantId, vector, plan.model());

        int groupSize = related.size() + 1;
        if (groupSize < minimumTickets) {
            detachFromSuggestions(tenantId, ticketId);
            return;
        }

        groupIntoIncident(ticket, tenantId, related);
    }

    private void forgetInactiveTicket(UUID tenantId, UUID ticketId) {
        embeddingRepository.findByTenantIdAndTicketId(tenantId, ticketId)
                .ifPresent(embeddingRepository::delete);
        detachFromSuggestions(tenantId, ticketId);
    }

    /**
     * Saves the vector under the hash of the content it was generated from. If
     * the ticket changed meanwhile, the correlation requested by that change
     * sees a different hash and regenerates it.
     */
    private void storeEmbedding(
            Ticket ticket,
            UUID tenantId,
            float[] vector,
            CorrelationPlan plan
    ) {
        Optional<TicketActiveEmbedding> stored =
                embeddingRepository.findByTenantIdAndTicketId(tenantId, ticket.getId());
        if (stored.isPresent()) {
            TicketActiveEmbedding outdated = stored.get();
            outdated.update(vector, plan.model(), plan.contentHash());
            embeddingRepository.save(outdated);
        } else {
            embeddingRepository.save(
                    new TicketActiveEmbedding(ticket, vector, plan.model(), plan.contentHash()));
        }
    }

    private boolean isUpToDate(TicketActiveEmbedding embedding, String contentHash, String model) {
        return embedding.getContentHash().equals(contentHash)
                && embedding.getEmbeddingModel().equals(model);
    }

    private String embeddingContent(Ticket ticket) {
        String serviceName = ticket.getService() == null
                ? SERVICE_NAME_IN_EMBEDDING_WHEN_UNKNOWN
                : ticket.getService().getName();
        return "Ticket: %s\nServiço: %s\nDescrição:\n%s"
                .formatted(ticket.getTitle(), serviceName, ticket.getDescription());
    }

    private List<ActiveSimilarTicketProjection> findRelatedActiveTickets(
            Ticket ticket,
            UUID tenantId,
            float[] vector,
            String model
    ) {
        Instant createdAfter = Instant.now().minus(Duration.ofHours(windowHours));
        List<ActiveSimilarTicketProjection> candidates = embeddingRepository.findSimilarActive(
                tenantId,
                ticket.getId(),
                EmbeddingVectors.toPgVectorLiteral(vector),
                model,
                createdAfter,
                minSimilarity,
                maxCandidates
        );

        UUID serviceId = serviceIdOf(ticket);
        return candidates.stream()
                .filter(candidate -> !requireSameService
                        || Objects.equals(serviceId, candidate.getServiceId()))
                .toList();
    }

    private void groupIntoIncident(
            Ticket ticket,
            UUID tenantId,
            List<ActiveSimilarTicketProjection> related
    ) {
        Set<UUID> groupTicketIds = new LinkedHashSet<>();
        groupTicketIds.add(ticket.getId());
        related.forEach(candidate -> groupTicketIds.add(candidate.getTicketId()));

        List<Incident> overlapping =
                incidentRepository.findActiveContainingAny(tenantId, groupTicketIds);
        Optional<Incident> existingSuggestion = overlapping.stream()
                .filter(incident -> incident.getStatus() == IncidentStatus.SUGGESTED)
                .findFirst();
        if (existingSuggestion.isEmpty() && !overlapping.isEmpty()) {
            // Never attach automatically to an incident a human already handled.
            return;
        }

        String serviceName = ticket.getService() == null
                ? SERVICE_NAME_IN_INCIDENT_WHEN_UNKNOWN
                : ticket.getService().getName();
        String explanation = explanation(related.size() + 1, serviceName);

        Incident incident = existingSuggestion.orElseGet(
                () -> createSuggestion(ticket, serviceName, explanation));

        associateTickets(incident, tenantId, groupTicketIds, similarityByTicketId(ticket, related));

        long associatedTickets =
                incidentTicketRepository.countByTenantIdAndIncidentId(tenantId, incident.getId());
        incident.refreshSuggestion(
                "Foram detectados " + associatedTickets
                        + " tickets ativos correlacionados por regras semânticas, "
                        + "temporais e de serviço.",
                explanation
        );
        realtimeService.publishAfterCommit(tenantId, incident.getId(), incident.getStatus());
    }

    private Incident createSuggestion(Ticket ticket, String serviceName, String explanation) {
        Incident created = incidentRepository.save(new Incident(
                ticket.getTenant(),
                ticket.getService(),
                "Possível falha em " + serviceName,
                SUGGESTION_DESCRIPTION,
                explanation
        ));
        historyRepository.save(
                IncidentHistory.create(created, null, "INCIDENT_SUGGESTED", null, null, null));
        return created;
    }

    private Map<UUID, Double> similarityByTicketId(
            Ticket source,
            List<ActiveSimilarTicketProjection> related
    ) {
        Map<UUID, Double> similarities = new HashMap<>();
        similarities.put(source.getId(), SOURCE_TICKET_SIMILARITY);
        related.forEach(candidate ->
                similarities.put(candidate.getTicketId(), candidate.getSimilarity()));
        return similarities;
    }

    private void associateTickets(
            Incident incident,
            UUID tenantId,
            Set<UUID> ticketIds,
            Map<UUID, Double> similarities
    ) {
        for (Ticket member : ticketRepository.findByTenantIdAndIdIn(tenantId, List.copyOf(ticketIds))) {
            boolean alreadyAssociated = incidentTicketRepository
                    .existsByTenantIdAndIncidentIdAndTicketId(
                            tenantId, incident.getId(), member.getId());
            if (alreadyAssociated) {
                continue;
            }

            incidentTicketRepository.save(new IncidentTicket(
                    incident,
                    member,
                    IncidentAssociationSource.AUTOMATIC,
                    similarities.get(member.getId())
            ));
            historyRepository.save(IncidentHistory.create(
                    incident, null, "TICKET_ASSOCIATED",
                    "ticketId", null, member.getId().toString()
            ));
        }
    }

    /**
     * Removes the ticket from incidents that are still only suggestions.
     * Manual links and incidents already confirmed are never touched.
     */
    private void detachFromSuggestions(UUID tenantId, UUID ticketId) {
        List<IncidentTicket> links = incidentTicketRepository
                .findAllByTenantIdAndTicketIdOrderByAssociatedAtDesc(tenantId, ticketId);

        for (IncidentTicket link : links) {
            if (link.getAssociationSource() != IncidentAssociationSource.AUTOMATIC) {
                continue;
            }

            Incident incident = incidentRepository
                    .findByIdAndTenantId(link.getIncidentId(), tenantId)
                    .orElse(null);
            if (incident == null || incident.getStatus() != IncidentStatus.SUGGESTED) {
                continue;
            }

            incidentTicketRepository.delete(link);
            historyRepository.save(IncidentHistory.create(
                    incident, null, "TICKET_REMOVED",
                    "ticketId", ticketId.toString(), null
            ));
            realtimeService.publishAfterCommit(tenantId, incident.getId(), incident.getStatus());
        }
    }

    private UUID serviceIdOf(Ticket ticket) {
        return ticket.getService() == null ? null : ticket.getService().getId();
    }

    private String explanation(int ticketCount, String serviceName) {
        return ("%d tickets do serviço %s superaram o limiar de similaridade %.2f, "
                + "foram abertos em até %d horas e permanecem ativos. "
                + "O score é similaridade vetorial, não uma probabilidade "
                + "nem uma causa raiz comprovada.")
                .formatted(ticketCount, serviceName, minSimilarity, windowHours);
    }

    /**
     * Outcome of the read phase. {@code storedEmbedding} is set when the
     * stored vector still matches the content and the model.
     */
    private record CorrelationPlan(
            boolean active,
            String content,
            String contentHash,
            String model,
            float[] storedEmbedding
    ) {

        static final CorrelationPlan INACTIVE = new CorrelationPlan(false, null, null, null, null);

        boolean needsEmbedding() {
            return active && storedEmbedding == null;
        }
    }
}
