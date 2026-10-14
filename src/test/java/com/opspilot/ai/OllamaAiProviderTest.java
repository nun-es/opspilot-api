package com.opspilot.ai;

import com.opspilot.dto.ai.AiTeamOption;
import com.opspilot.dto.ai.SimilarTicketContext;
import com.opspilot.dto.ai.TicketAiResult;
import com.opspilot.enums.TicketPriority;
import com.opspilot.enums.TicketType;
import com.opspilot.exception.AiProviderPermanentException;
import com.opspilot.exception.AiProviderTransientException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;

class OllamaAiProviderTest {

    private MockRestServiceServer server;
    private OllamaAiProvider provider;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder()
                .baseUrl("http://ollama:11434");
        server = MockRestServiceServer.bindTo(builder).build();
        provider = new OllamaAiProvider(
                builder.build(),
                new ObjectMapper(),
                "qwen2.5:3b"
        );
    }

    @Test
    void shouldSendTicketContextAndDeserializeStructuredResult() {
        UUID teamId = UUID.randomUUID();
        UUID sourceTicketId = UUID.randomUUID();
        server.expect(requestTo("http://ollama:11434/api/generate"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.model").value("qwen2.5:3b"))
                .andExpect(jsonPath("$.format").value("json"))
                .andExpect(jsonPath("$.stream").value(false))
                .andExpect(jsonPath("$.prompt").value(containsString("Payment unavailable")))
                .andExpect(jsonPath("$.prompt").value(containsString("Customers receive error 500")))
                .andExpect(jsonPath("$.prompt").value(containsString("Payments")))
                .andExpect(jsonPath("$.prompt").value(containsString(teamId.toString())))
                .andExpect(jsonPath("$.prompt").value(containsString("Platform Team")))
                .andExpect(jsonPath("$.prompt").value(containsString(sourceTicketId.toString())))
                .andExpect(jsonPath("$.prompt").value(containsString("Restarted payment worker")))
                .andExpect(jsonPath("$.prompt").value(containsString("[LOW, MEDIUM, HIGH, CRITICAL]")))
                .andExpect(jsonPath("$.prompt").value(containsString("[REQUEST, QUESTION, PROBLEM, INCIDENT]")))
                .andExpect(jsonPath("$.prompt").value(containsString("suggestedActions")))
                .andRespond(withSuccess("""
                        {
                          "model": "qwen2.5:3b",
                          "response": "{\\\"suggestedPriority\\\":\\\"CRITICAL\\\",\\\"suggestedType\\\":\\\"INCIDENT\\\",\\\"suggestedTeamId\\\":\\\"%s\\\",\\\"suggestedActions\\\":[\\\"Check the payment service health\\\",\\\"Inspect recent error logs\\\",\\\"Verify upstream dependencies\\\"],\\\"summary\\\":\\\"Payments unavailable\\\",\\\"reason\\\":\\\"Production outage\\\"}",
                          "done": true
                        }
                        """.formatted(teamId), MediaType.APPLICATION_JSON));

        TicketAiResult result = provider.analyzeTicket(
                "Payment unavailable",
                "Customers receive error 500",
                "Payments",
                List.of(new AiTeamOption(teamId, "Platform Team")),
                List.of(new SimilarTicketContext(sourceTicketId, "Previous failure",
                        "HTTP 500", "Restarted payment worker", 0.91))
        );

        assertEquals(TicketPriority.CRITICAL, result.suggestedPriority());
        assertEquals(TicketType.INCIDENT, result.suggestedType());
        assertEquals(teamId, result.suggestedTeamId());
        assertEquals(
                List.of(
                        "Check the payment service health",
                        "Inspect recent error logs",
                        "Verify upstream dependencies"
                ),
                result.suggestedActions()
        );
        assertEquals("Payments unavailable", result.summary());
        assertEquals("Production outage", result.reason());
        server.verify();
    }

    @Test
    void shouldRejectResponseWithoutGeneratedContent() {
        server.expect(requestTo("http://ollama:11434/api/generate"))
                .andRespond(withSuccess("""
                        {
                          "model": "qwen2.5:3b",
                          "done": true
                        }
                        """, MediaType.APPLICATION_JSON));

        AiProviderPermanentException exception = assertThrows(
                AiProviderPermanentException.class,
                () -> provider.analyzeTicket("Title", "Description", "Service", List.of(), List.of())
        );

        assertEquals("Ollama returned an empty response", exception.getMessage());
        server.verify();
    }

    @Test
    void shouldClassifyInvalidGeneratedJsonAsPermanentFailure() {
        server.expect(requestTo("http://ollama:11434/api/generate"))
                .andRespond(withSuccess("""
                        {
                          "model": "qwen2.5:3b",
                          "response": "not-json",
                          "done": true
                        }
                        """, MediaType.APPLICATION_JSON));

        AiProviderPermanentException exception = assertThrows(
                AiProviderPermanentException.class,
                () -> provider.analyzeTicket("Title", "Description", "Service", List.of(), List.of())
        );

        assertEquals("Ollama returned invalid analysis JSON", exception.getMessage());
        server.verify();
    }

    @Test
    void shouldClassifyOllamaServerErrorAsTransientFailure() {
        server.expect(requestTo("http://ollama:11434/api/generate"))
                .andRespond(withServerError());

        AiProviderTransientException exception = assertThrows(
                AiProviderTransientException.class,
                () -> provider.analyzeTicket("Title", "Description", "Service", List.of(), List.of())
        );

        assertEquals("Ollama temporarily failed with HTTP 500", exception.getMessage());
        server.verify();
    }
}
