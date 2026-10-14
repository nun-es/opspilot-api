package com.opspilot.ai;

import com.opspilot.exception.AiProviderPermanentException;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class OllamaEmbeddingProviderTest {
    @Test void sendsConfiguredModelAndContentToEmbedEndpoint() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://ollama:11434");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        OllamaEmbeddingProvider provider = new OllamaEmbeddingProvider(builder.build(), "nomic-embed-text");
        server.expect(requestTo("http://ollama:11434/api/embed"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(jsonPath("$.model").value("nomic-embed-text"))
                .andExpect(jsonPath("$.input").value("Ticket content"))
                .andRespond(withSuccess("{\"embeddings\":[[0.2,0.3]]}", MediaType.APPLICATION_JSON));

        assertEquals(List.of(0.2, 0.3), provider.generateEmbedding("Ticket content"));
        assertEquals("nomic-embed-text", provider.modelName());
        server.verify();
    }

    @Test void rejectsEmptyEmbeddingResponse() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://ollama:11434");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        OllamaEmbeddingProvider provider = new OllamaEmbeddingProvider(builder.build(), "nomic-embed-text");
        server.expect(requestTo("http://ollama:11434/api/embed"))
                .andRespond(withSuccess("{\"embeddings\":[]}", MediaType.APPLICATION_JSON));

        assertThrows(AiProviderPermanentException.class,
                () -> provider.generateEmbedding("Ticket content"));
        server.verify();
    }
}
