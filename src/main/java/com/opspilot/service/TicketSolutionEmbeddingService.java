package com.opspilot.service;

import com.opspilot.ai.OllamaEmbeddingProvider;
import com.opspilot.enums.TicketStatus;
import com.opspilot.model.Ticket;
import com.opspilot.model.TicketSolutionEmbedding;
import com.opspilot.repository.TicketRepository;
import com.opspilot.repository.TicketSolutionEmbeddingRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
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
        String contentHash = sha256(content);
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

        List<Double> values =
                embeddingProvider.generateEmbedding(content);

        if (values.size() != 768) {
            throw new IllegalStateException(
                    "Embedding must contain 768 dimensions"
            );
        }

        float[] vector = new float[values.size()];
        boolean nonZero = false;

        for (int i = 0; i < values.size(); i++) {
            Double value = values.get(i);

            if (value == null || !Double.isFinite(value)) {
                throw new IllegalStateException(
                        "Invalid embedding value"
                );
            }

            vector[i] = value.floatValue();
            if (!Float.isFinite(vector[i])) {
                throw new IllegalStateException("Embedding value exceeds pgvector range");
            }
            nonZero |= vector[i] != 0.0f;
        }

        if (!nonZero) {
            throw new IllegalStateException("Cosine similarity requires a nonzero embedding");
        }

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

    private String sha256(String content) {
        try {
            MessageDigest digest =
                    MessageDigest.getInstance("SHA-256");

            byte[] hash = digest.digest(
                    content.getBytes(StandardCharsets.UTF_8)
            );

            return HexFormat.of().formatHex(hash);

        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(
                    "SHA-256 unavailable", exception
            );
        }
    }
}
