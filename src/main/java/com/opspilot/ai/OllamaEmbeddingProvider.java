package com.opspilot.ai;

import com.opspilot.exception.AiProviderPermanentException;
import com.opspilot.exception.AiProviderTransientException;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatusCode;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.util.List;

@Component
public class OllamaEmbeddingProvider {

    private final RestClient restClient;
    private final String model;

    public OllamaEmbeddingProvider(
            @Qualifier("ollamaRestClient") RestClient restClient,
            @Value("${OLLAMA_EMBEDDING_MODEL:nomic-embed-text}") String model
    ) {
        this.restClient = restClient;
        this.model = model;
    }

    public List<Double> generateEmbedding(String text) {

        if (text == null || text.isBlank()) {
            throw new IllegalArgumentException("Embedding text cannot be empty");
        }

        EmbeddingResponse response;

        try {
            response = restClient
                    .post()
                    .uri("/api/embed")
                    .body(new EmbeddingRequest(model, text))
                    .retrieve()
                    .body(EmbeddingResponse.class);

        } catch (ResourceAccessException exception) {
            throw new AiProviderTransientException(
                    "Could not reach Ollama",
                    exception
            );

        } catch (RestClientResponseException exception) {
            HttpStatusCode status = exception.getStatusCode();

            if (status.is5xxServerError()
                    || status.value() == 408
                    || status.value() == 429) {
                throw new AiProviderTransientException(
                        "Ollama embedding temporarily failed",
                        exception
                );
            }

            throw new AiProviderPermanentException(
                    "Ollama rejected embedding request",
                    exception
            );

        } catch (RestClientException exception) {
            throw new AiProviderPermanentException(
                    "Invalid Ollama embedding response",
                    exception
            );
        }

        if (response == null
                || response.embeddings() == null
                || response.embeddings().isEmpty()
                || response.embeddings().getFirst() == null
                || response.embeddings().getFirst().isEmpty()) {
            throw new AiProviderPermanentException(
                    "Ollama returned an empty embedding"
            );
        }

        return response.embeddings().getFirst();
    }

    public String modelName() {
        return model;
    }

    public record EmbeddingRequest(
            String model,
            String input
    ) {
    }

    public record EmbeddingResponse(
            List<List<Double>> embeddings
    ) {
    }
}
