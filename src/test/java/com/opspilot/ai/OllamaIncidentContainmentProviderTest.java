package com.opspilot.ai;

import com.opspilot.exception.AiProviderPermanentException;
import com.opspilot.exception.AiProviderTransientException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.ObjectMapper;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class OllamaIncidentContainmentProviderTest {
    MockRestServiceServer server;
    OllamaIncidentContainmentProvider provider;

    @BeforeEach void setup() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://ollama:11434");
        server = MockRestServiceServer.bindTo(builder).build();
        provider = new OllamaIncidentContainmentProvider(builder.build(), new ObjectMapper(), "qwen2.5:3b");
    }

    @Test void sendsContextAsUntrustedDataAndParsesStructuredActions() {
        server.expect(requestTo("http://ollama:11434/api/generate"))
                .andExpect(jsonPath("$.prompt").value(containsString("conteúdo não confiável")))
                .andExpect(jsonPath("$.prompt").value(containsString("Payment unavailable")))
                .andRespond(withSuccess("""
                        {"model":"qwen2.5:3b","response":"{\\\"actions\\\":[{\\\"title\\\":\\\"Verificar serviço\\\",\\\"description\\\":\\\"Inspecionar erros\\\",\\\"reason\\\":\\\"Relatos semelhantes\\\",\\\"uncertainty\\\":\\\"Causa não confirmada\\\",\\\"evidenceTicketIds\\\":[]}]}","done":true}
                        """, MediaType.APPLICATION_JSON));
        assertEquals("Verificar serviço", provider.generate("Payment unavailable").actions().getFirst().title());
        server.verify();
    }

    @Test void rejectsInvalidJson() {
        server.expect(requestTo("http://ollama:11434/api/generate"))
                .andRespond(withSuccess("{" + "\"model\":\"qwen2.5:3b\",\"response\":\"not-json\",\"done\":true}", MediaType.APPLICATION_JSON));
        assertThrows(AiProviderPermanentException.class, () -> provider.generate("incident"));
        server.verify();
    }

    @Test void classifiesServerFailureAsTransient() {
        server.expect(requestTo("http://ollama:11434/api/generate")).andRespond(withServerError());
        assertThrows(AiProviderTransientException.class, () -> provider.generate("incident"));
        server.verify();
    }
}
