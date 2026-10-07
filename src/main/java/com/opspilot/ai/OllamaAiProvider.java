package com.opspilot.ai;

import com.opspilot.dto.ai.OllamaRequest;
import com.opspilot.dto.ai.OllamaResponse;
import com.opspilot.dto.ai.TicketAiResult;
import com.opspilot.enums.TicketPriority;
import com.opspilot.enums.TicketType;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.ObjectMapper;

import java.util.Arrays;

@Component
public class OllamaAiProvider implements AiProvider {

    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    private final String model;

    public OllamaAiProvider(
            RestClient.Builder restClientBuilder,
            ObjectMapper objectMapper,
            @Value("${app.ai.ollama.base-url}") String baseUrl,
            @Value("${app.ai.ollama.model}") String model
    ) {
        this.restClient = restClientBuilder
                .baseUrl(baseUrl)
                .build();

        this.objectMapper = objectMapper;
        this.model = model;
    }


    @Override
    public TicketAiResult analyzeTicket(String title, String description, String managedServiceName) {
        String prompt = buildPrompt(title, description, managedServiceName);

        OllamaRequest request = new OllamaRequest(model, prompt, "json", false);

        OllamaResponse response = restClient
                .post()
                .uri("/api/generate")
                .body(request)
                .retrieve()
                .body(OllamaResponse.class);

        if (response == null || response.response() == null) {
            throw new IllegalStateException(
                    "Ollama returned an empty response"
            );
        }

        return objectMapper.readValue(
                response.response(),
                TicketAiResult.class
        );
    }

    private String buildPrompt(
            String title,
            String description,
            String managedServiceName
    ) {
        return """
                You are responsible for triaging support tickets.

                Analyze the following ticket:

                Title:
                %s

                Description:
                %s

                Managed service:
                %s

                Allowed priorities:
                %s

                Allowed ticket types:
                %s

                Return ONLY valid JSON using exactly this structure:

                {
                  "suggestedPriority": "PRIORITY",
                  "suggestedType": "TYPE",
                  "summary": "short summary",
                  "reason": "short explanation for the classification"
                }

                Rules:
                - suggestedPriority must be one of the allowed priorities.
                - suggestedType must be one of the allowed ticket types.
                - Do not include markdown.
                - Do not include text outside the JSON.
                - Keep summary and reason concise.
                """
                .formatted(
                        title,
                        description,
                        managedServiceName,
                        Arrays.toString(TicketPriority.values()),
                        Arrays.toString(TicketType.values())
                );
    }
}
