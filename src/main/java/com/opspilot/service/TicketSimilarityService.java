package com.opspilot.service;

import com.opspilot.ai.OllamaEmbeddingProvider;
import com.opspilot.repository.SimilarTicketProjection;
import com.opspilot.repository.TicketSolutionEmbeddingRepository;
import com.opspilot.util.EmbeddingVectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

@Service
public class TicketSimilarityService {

    private static final int MAX_RESULTS = 5;

    private final OllamaEmbeddingProvider embeddingProvider;
    private final TicketSolutionEmbeddingRepository embeddingRepository;
    private final double minSimilarity;

    public TicketSimilarityService(
            OllamaEmbeddingProvider embeddingProvider,
            TicketSolutionEmbeddingRepository embeddingRepository,
            @Value("${RAG_MIN_SIMILARITY:0.75}") double minSimilarity
    ) {
        if (!Double.isFinite(minSimilarity)
                || minSimilarity < 0
                || minSimilarity > 1) {
            throw new IllegalArgumentException(
                    "RAG minimum similarity must be between 0 and 1"
            );
        }

        this.embeddingProvider = embeddingProvider;
        this.embeddingRepository = embeddingRepository;
        this.minSimilarity = minSimilarity;
    }

    public List<SimilarTicketProjection> findSimilarTickets(
            UUID tenantId,
            String title,
            String description
    ) {
        Objects.requireNonNull(tenantId, "Tenant ID is required");

        if (title == null || title.isBlank()
                || description == null || description.isBlank()) {
            throw new IllegalArgumentException(
                    "Ticket title and description are required"
            );
        }

        String content = """
                Ticket: %s
                
                Description:
                %s
                """.formatted(title, description);

        float[] vector = EmbeddingVectors.fromProviderValues(
                embeddingProvider.generateEmbedding(content)
        );

        return embeddingRepository.findSimilarTickets(
                tenantId,
                EmbeddingVectors.toPgVectorLiteral(vector),
                embeddingProvider.modelName(),
                minSimilarity,
                MAX_RESULTS
        );
    }
}
