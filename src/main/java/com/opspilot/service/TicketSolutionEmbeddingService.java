package com.opspilot.service;

import com.opspilot.ai.OllamaEmbeddingProvider;
import com.opspilot.enums.TicketStatus;
import com.opspilot.model.Ticket;
import com.opspilot.model.TicketSolutionEmbedding;
import com.opspilot.repository.TicketRepository;
import com.opspilot.repository.TicketSolutionEmbeddingRepository;
import com.opspilot.util.EmbeddingVectors;
import com.opspilot.util.Sha256;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class TicketSolutionEmbeddingService {

    private final TicketRepository ticketRepository;
    private final TicketSolutionEmbeddingRepository embeddingRepository;
    private final OllamaEmbeddingProvider embeddingProvider;

    @Transactional
    public void indexTicket(UUID tenantId, UUID ticketId) {

        Ticket ticket = ticketRepository
                .findForEmbeddingByIdAndTenant_Id(ticketId, tenantId)
                .orElseThrow(() ->
                        new IllegalArgumentException("Ticket not found")
                );

        if (!isIndexable(ticket)) {
            embeddingRepository
                    .findByTenantIdAndTicketId(tenantId, ticketId)
                    .ifPresent(embeddingRepository::delete);
            return;
        }

        String content = buildContent(ticket);
        String contentHash = Sha256.hex(content);
        String model = embeddingProvider.modelName();

        Optional<TicketSolutionEmbedding> existing =
                embeddingRepository.findByTenantIdAndTicketId(
                        tenantId, ticketId
                );

        if (existing.isPresent()) {
            TicketSolutionEmbedding stored = existing.get();

            if (stored.getContentHash().equals(contentHash)
                    && stored.getEmbeddingModel().equals(model)) {
                return;
            }
        }

        float[] vector = EmbeddingVectors.fromProviderValues(
                embeddingProvider.generateEmbedding(content)
        );

        TicketSolutionEmbedding embedding = existing.orElseGet(
                () -> new TicketSolutionEmbedding(
                        ticket, vector, model, contentHash
                )
        );

        if (existing.isPresent()) {
            embedding.updateEmbedding(
                    vector, model, contentHash
            );
        }

        embeddingRepository.save(embedding);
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
}
