package com.opspilot.service;

import com.opspilot.ai.OllamaEmbeddingProvider;
import com.opspilot.repository.SimilarTicketProjection;
import com.opspilot.repository.TicketSolutionEmbeddingRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Objects;
import java.util.StringJoiner;
import java.util.UUID;

@Service
public class TicketSimilarityService {

    private static final int EMBEDDING_DIMENSIONS = 768;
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

        List<Double> values = embeddingProvider.generateEmbedding(content);

        String vector = toPgVector(values);

        return embeddingRepository.findSimilarTickets(
                tenantId,
                vector,
                embeddingProvider.modelName(),
                minSimilarity,
                MAX_RESULTS
        );
    }

    private String toPgVector(List<Double> values) {

        if (values == null || values.size() != EMBEDDING_DIMENSIONS) {
            throw new IllegalStateException(
                    "Embedding must contain 768 dimensions"
            );
        }

        StringJoiner joiner = new StringJoiner(",", "[", "]");

        boolean nonZero = false;
        for (Double value : values) {
            if (value == null || !Double.isFinite(value)) {
                throw new IllegalStateException(
                        "Invalid embedding value"
                );
            }

            float component = value.floatValue();
            if (!Float.isFinite(component)) {
                throw new IllegalStateException("Embedding value exceeds pgvector range");
            }
            nonZero |= component != 0.0f;
            joiner.add(Float.toString(component));
        }

        if (!nonZero) {
            throw new IllegalStateException("Cosine similarity requires a nonzero embedding");
        }
        return joiner.toString();
    }
}