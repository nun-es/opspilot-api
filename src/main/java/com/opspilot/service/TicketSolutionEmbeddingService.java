package com.opspilot.service;

import com.opspilot.ai.OllamaEmbeddingProvider;
import com.opspilot.enums.TicketStatus;
import com.opspilot.exception.TicketNotFoundException;
import com.opspilot.model.Ticket;
import com.opspilot.model.TicketSolutionEmbedding;
import com.opspilot.repository.TicketRepository;
import com.opspilot.repository.TicketSolutionEmbeddingRepository;
import com.opspilot.util.EmbeddingVectors;
import com.opspilot.util.Sha256;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Optional;
import java.util.UUID;

/**
 * Stores the embedding of a resolved ticket, used by the RAG search.
 *
 * <p>The embedding provider is called with no transaction open, so no
 * database connection or row lock is held while waiting for the model:
 * <ol>
 *     <li>a short transaction reads the ticket and decides what to do;</li>
 *     <li>the embedding is generated outside any transaction;</li>
 *     <li>a short transaction locks the ticket and stores the result.</li>
 * </ol>
 */
@Service
@RequiredArgsConstructor
public class TicketSolutionEmbeddingService {

    private final TicketRepository ticketRepository;
    private final TicketSolutionEmbeddingRepository embeddingRepository;
    private final OllamaEmbeddingProvider embeddingProvider;
    private final TransactionTemplate transactionTemplate;

    public void indexTicket(UUID tenantId, UUID ticketId) {
        EmbeddingPlan plan = transactionTemplate.execute(status -> plan(tenantId, ticketId));
        if (plan == null) {
            return;
        }

        float[] vector = EmbeddingVectors.fromProviderValues(
                embeddingProvider.generateEmbedding(plan.content())
        );

        transactionTemplate.executeWithoutResult(status -> store(tenantId, ticketId, plan, vector));
    }

    /** Returns what must be embedded, or {@code null} when there is nothing to generate. */
    private EmbeddingPlan plan(UUID tenantId, UUID ticketId) {
        Ticket ticket = ticketRepository.findByIdAndTenantId(ticketId, tenantId)
                .orElseThrow(TicketNotFoundException::new);

        if (!isIndexable(ticket)) {
            removeEmbedding(tenantId, ticketId);
            return null;
        }

        String content = buildContent(ticket);
        EmbeddingPlan plan = new EmbeddingPlan(content, Sha256.hex(content), embeddingProvider.modelName());

        boolean upToDate = embeddingRepository.findByTenantIdAndTicketId(tenantId, ticketId)
                .filter(stored -> plan.matches(stored.getContentHash(), stored.getEmbeddingModel()))
                .isPresent();
        return upToDate ? null : plan;
    }

    /**
     * Saves the vector under the hash of the content it was generated from. If
     * the ticket changed meanwhile, the next indexing sees a different hash and
     * regenerates it.
     */
    private void store(UUID tenantId, UUID ticketId, EmbeddingPlan plan, float[] vector) {
        // The row lock serializes concurrent deliveries only for this short write.
        Ticket ticket = ticketRepository.findForEmbeddingByIdAndTenant_Id(ticketId, tenantId)
                .orElseThrow(TicketNotFoundException::new);

        if (!isIndexable(ticket)) {
            removeEmbedding(tenantId, ticketId);
            return;
        }

        Optional<TicketSolutionEmbedding> existing =
                embeddingRepository.findByTenantIdAndTicketId(tenantId, ticketId);
        if (existing.isPresent()) {
            TicketSolutionEmbedding stored = existing.get();
            if (plan.matches(stored.getContentHash(), stored.getEmbeddingModel())) {
                return;
            }
            stored.updateEmbedding(vector, plan.model(), plan.contentHash());
            embeddingRepository.save(stored);
        } else {
            embeddingRepository.save(
                    new TicketSolutionEmbedding(ticket, vector, plan.model(), plan.contentHash()));
        }
    }

    private void removeEmbedding(UUID tenantId, UUID ticketId) {
        embeddingRepository.findByTenantIdAndTicketId(tenantId, ticketId)
                .ifPresent(embeddingRepository::delete);
    }

    private boolean isIndexable(Ticket ticket) {
        return (ticket.getStatus() == TicketStatus.RESOLVED
                || ticket.getStatus() == TicketStatus.CLOSED)
                && ticket.getResolutionDescription() != null
                && !ticket.getResolutionDescription().isBlank();
    }

    private String buildContent(Ticket ticket) {
        return """
                Ticket: %s

                Description:
                %s

                Resolution:
                %s
                """.formatted(
                ticket.getTitle(),
                ticket.getDescription(),
                ticket.getResolutionDescription()
        );
    }

    private record EmbeddingPlan(String content, String contentHash, String model) {

        boolean matches(String storedHash, String storedModel) {
            return contentHash.equals(storedHash) && model.equals(storedModel);
        }
    }
}
