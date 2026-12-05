package com.opspilot.exception.handler;

import com.opspilot.config.SecurityConfig;
import com.opspilot.exception.EmailAlreadyInUseException;
import com.opspilot.exception.IncidentNotFoundException;
import com.opspilot.exception.InvalidAiAnalysisStateException;
import com.opspilot.exception.InvalidAttachmentStateException;
import com.opspilot.exception.InvalidIncidentQueryException;
import com.opspilot.exception.InvalidIncidentStateException;
import com.opspilot.exception.InvalidTicketStateException;
import com.opspilot.exception.TenantMismatchException;
import com.opspilot.exception.TicketNotFoundException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;

import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Exercises both advices together, through the real MVC pipeline, so that the
 * precedence between {@link RequestExceptionHandler} and the catch-all in
 * {@link GlobalExceptionHandler} is covered.
 */
@WebMvcTest(ExceptionHandlingTest.ThrowingEndpoints.class)
@Import({SecurityConfig.class, ExceptionHandlingTest.ThrowingEndpoints.class})
class ExceptionHandlingTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private UserDetailsService userDetailsService;
    @MockitoBean
    private JwtDecoder jwtDecoder;

    @ParameterizedTest(name = "{0} -> {1} {2}")
    @CsvSource({
            "invalid-ai-analysis-state, 409, INVALID_AI_ANALYSIS_STATE",
            "invalid-ticket-state, 409, INVALID_TICKET_STATE",
            "invalid-attachment-state, 409, INVALID_ATTACHMENT_STATE",
            "invalid-incident-state, 409, INVALID_INCIDENT_STATE",
            "email-in-use, 409, EMAIL_ALREADY_IN_USE",
            "data-integrity, 409, DATA_INTEGRITY_CONFLICT",
            "ticket-not-found, 404, RESOURCE_NOT_FOUND",
            "incident-not-found, 404, INCIDENT_NOT_FOUND",
            "invalid-incident-query, 400, INVALID_INCIDENT_QUERY",
            "tenant-mismatch, 400, TENANT_MISMATCH"
    })
    void mapsDomainExceptionsToTheirStatusAndCode(String scenario, int status, String code)
            throws Exception {
        mockMvc.perform(get("/test-errors/throw/{scenario}", scenario).with(authenticatedUser()))
                .andExpect(status().is(status))
                .andExpect(jsonPath("$.code").value(code))
                .andExpect(jsonPath("$.errorId").doesNotExist());
    }

    @Test
    void aiAnalysisStateConflictKeepsTheDomainMessage() throws Exception {
        mockMvc.perform(get("/test-errors/throw/invalid-ai-analysis-state")
                        .with(authenticatedUser()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.title").value("Invalid AI analysis state"))
                .andExpect(jsonPath("$.detail").value("AI analysis has already been reviewed"));
    }

    @Test
    void unexpectedIllegalStateStillBecomesInternalErrorWithoutLeakingTheMessage()
            throws Exception {
        mockMvc.perform(get("/test-errors/throw/unexpected").with(authenticatedUser()))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
                .andExpect(jsonPath("$.errorId").exists())
                .andExpect(jsonPath("$.detail", not(containsString("database password"))));
    }

    @Test
    void invalidPathVariableIsABadRequestNotAnInternalError() throws Exception {
        mockMvc.perform(get("/test-errors/by-id/{id}", "not-a-uuid").with(authenticatedUser()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_FIELD_VALUE"))
                .andExpect(jsonPath("$.errors[0].field").value("id"))
                .andExpect(jsonPath("$.errors[0].message").value("Field 'id' must be a valid UUID"));
    }

    @Test
    void failedBeanValidationListsEachInvalidField() throws Exception {
        mockMvc.perform(post("/test-errors/body")
                        .with(authenticatedUser())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.detail").value("Validation failed for 1 field"))
                .andExpect(jsonPath("$.errors[0].field").value("name"));
    }

    @Test
    void malformedJsonIsABadRequest() throws Exception {
        mockMvc.perform(post("/test-errors/body")
                        .with(authenticatedUser())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST_BODY"));
    }

    @Test
    void wronglyTypedJsonFieldIsReportedByName() throws Exception {
        mockMvc.perform(post("/test-errors/body")
                        .with(authenticatedUser())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"ok\", \"quantity\": \"many\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_FIELD_VALUE"))
                .andExpect(jsonPath("$.errors[0].field").value("quantity"));
    }

    @Test
    void missingRequiredParameterIsABadRequest() throws Exception {
        mockMvc.perform(get("/test-errors/required-param").with(authenticatedUser()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_FIELD_VALUE"))
                .andExpect(jsonPath("$.errors[0].field").value("q"));
    }

    @Test
    void unsupportedMethodListsTheSupportedOnes() throws Exception {
        mockMvc.perform(delete("/test-errors/throw/unexpected").with(authenticatedUser()))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.code").value("METHOD_NOT_ALLOWED"))
                .andExpect(jsonPath("$.detail", containsString("GET")));
    }

    @Test
    void unsupportedMediaTypeIsReported() throws Exception {
        mockMvc.perform(post("/test-errors/body")
                        .with(authenticatedUser())
                        .contentType(MediaType.TEXT_PLAIN)
                        .content("name"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.code").value("UNSUPPORTED_MEDIA_TYPE"));
    }

    @Test
    void unknownEndpointIsNotFound() throws Exception {
        mockMvc.perform(get("/test-errors/does-not-exist").with(authenticatedUser()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ENDPOINT_NOT_FOUND"));
    }

    private RequestPostProcessor authenticatedUser() {
        return jwt()
                .jwt(token -> token
                        .subject(UUID.randomUUID().toString())
                        .claim("tenantId", UUID.randomUUID().toString()))
                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));
    }

    /**
     * Test-only endpoints that fail on purpose. It is a nested class, so
     * component scanning of the application never picks it up; only this test
     * registers it (through {@code @Import}).
     */
    @Controller
    @RequestMapping("/test-errors")
    static class ThrowingEndpoints {

        private static final Map<String, Supplier<RuntimeException>> FAILURES = Map.ofEntries(
                Map.entry("invalid-ai-analysis-state", () ->
                        new InvalidAiAnalysisStateException("AI analysis has already been reviewed")),
                Map.entry("invalid-ticket-state", () -> new InvalidTicketStateException("state")),
                Map.entry("invalid-attachment-state", () ->
                        new InvalidAttachmentStateException("state")),
                Map.entry("invalid-incident-state", () ->
                        new InvalidIncidentStateException("state")),
                Map.entry("email-in-use", () -> new EmailAlreadyInUseException("in use")),
                Map.entry("data-integrity", () -> new DataIntegrityViolationException("constraint")),
                Map.entry("ticket-not-found", TicketNotFoundException::new),
                Map.entry("incident-not-found", IncidentNotFoundException::new),
                Map.entry("invalid-incident-query", InvalidIncidentQueryException::new),
                Map.entry("tenant-mismatch", TenantMismatchException::new),
                Map.entry("unexpected", () -> new IllegalStateException("database password leaked"))
        );

        @GetMapping("/throw/{scenario}")
        @ResponseBody
        String fail(@PathVariable String scenario) {
            throw FAILURES.get(scenario).get();
        }

        @GetMapping("/by-id/{id}")
        @ResponseBody
        String byId(@PathVariable UUID id) {
            return id.toString();
        }

        @GetMapping("/required-param")
        @ResponseBody
        String requiredParam(@RequestParam String q) {
            return q;
        }

        @PostMapping(value = "/body", consumes = MediaType.APPLICATION_JSON_VALUE)
        @ResponseBody
        String body(@Valid @RequestBody Payload payload) {
            return payload.name();
        }

        record Payload(@NotBlank String name, Integer quantity) {
        }
    }
}
