package com.opspilot.controller;

import com.opspilot.config.SecurityConfig;
import com.opspilot.dto.response.TicketAiAnalysisResponse;
import com.opspilot.enums.AiAnalysisStatus;
import com.opspilot.enums.AiReviewStatus;
import com.opspilot.exception.InvalidAiAnalysisStateException;
import com.opspilot.exception.TicketAiAnalysisNotFoundException;
import com.opspilot.service.TicketAiService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(TicketAiController.class)
@Import(SecurityConfig.class)
class TicketAiControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private TicketAiService ticketAiService;
    @MockitoBean
    private UserDetailsService userDetailsService;
    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Test
    void authenticatedTenantUserCanReadAnalysisWithoutCrossTenantInput() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        TicketAiAnalysisResponse response = response(ticketId, AiReviewStatus.PENDING);
        when(ticketAiService.findByTicket(ticketId, tenantId)).thenReturn(response);

        mockMvc.perform(get("/api/v1/tickets/{ticketId}/ai-analysis", ticketId)
                        .with(authenticatedJwt(tenantId, userId, "CUSTOMER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ticketId").value(ticketId.toString()))
                .andExpect(jsonPath("$.status").value("COMPLETED"));

        verify(ticketAiService).findByTicket(ticketId, tenantId);
    }

    @Test
    void returnsNotFoundWhileAsyncAnalysisHasNotBeenCreated() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        when(ticketAiService.findByTicket(ticketId, tenantId))
                .thenThrow(new TicketAiAnalysisNotFoundException());

        mockMvc.perform(get("/api/v1/tickets/{ticketId}/ai-analysis", ticketId)
                        .with(authenticatedJwt(tenantId, UUID.randomUUID(), "ADMIN")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"))
                .andExpect(jsonPath("$.detail").value("Ticket Ai Analysis not found"))
                .andExpect(jsonPath("$.errorId").doesNotExist());

        verify(ticketAiService).findByTicket(ticketId, tenantId);
    }

    @ParameterizedTest
    @ValueSource(strings = {"ADMIN", "MANAGER", "AGENT"})
    void internalRolesCanAcceptSuggestions(String role) throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();

        mockMvc.perform(post("/api/v1/tickets/{ticketId}/ai-analysis/accept", ticketId)
                        .with(authenticatedJwt(tenantId, userId, role)))
                .andExpect(status().isOk());

        verify(ticketAiService).acceptSuggestion(ticketId, tenantId, userId);
    }

    @Test
    void internalRoleCanRejectSuggestions() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        when(ticketAiService.rejectSuggestion(ticketId, tenantId))
                .thenReturn(response(ticketId, AiReviewStatus.REJECTED));

        mockMvc.perform(post("/api/v1/tickets/{ticketId}/ai-analysis/reject", ticketId)
                        .with(authenticatedJwt(tenantId, userId, "AGENT")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reviewStatus").value("REJECTED"));

        verify(ticketAiService).rejectSuggestion(ticketId, tenantId);
    }

    @Test
    void acceptingAnAlreadyReviewedAnalysisReturnsConflict() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        when(ticketAiService.acceptSuggestion(ticketId, tenantId, userId))
                .thenThrow(new InvalidAiAnalysisStateException(
                        "AI analysis has already been reviewed"));

        mockMvc.perform(post("/api/v1/tickets/{ticketId}/ai-analysis/accept", ticketId)
                        .with(authenticatedJwt(tenantId, userId, "AGENT")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_AI_ANALYSIS_STATE"))
                .andExpect(jsonPath("$.detail").value("AI analysis has already been reviewed"))
                .andExpect(jsonPath("$.errorId").doesNotExist());
    }

    @Test
    void rejectingAnAnalysisThatIsNotCompletedReturnsConflict() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        when(ticketAiService.rejectSuggestion(ticketId, tenantId))
                .thenThrow(new InvalidAiAnalysisStateException("AI analysis is not completed"));

        mockMvc.perform(post("/api/v1/tickets/{ticketId}/ai-analysis/reject", ticketId)
                        .with(authenticatedJwt(tenantId, UUID.randomUUID(), "MANAGER")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_AI_ANALYSIS_STATE"))
                .andExpect(jsonPath("$.detail").value("AI analysis is not completed"));
    }

    @Test
    void customerCannotReviewAiSuggestions() throws Exception {
        RequestPostProcessor customer = authenticatedJwt(
                UUID.randomUUID(), UUID.randomUUID(), "CUSTOMER");
        UUID ticketId = UUID.randomUUID();

        mockMvc.perform(post("/api/v1/tickets/{ticketId}/ai-analysis/accept", ticketId)
                        .with(customer))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));

        mockMvc.perform(post("/api/v1/tickets/{ticketId}/ai-analysis/reject", ticketId)
                        .with(authenticatedJwt(UUID.randomUUID(), UUID.randomUUID(), "CUSTOMER")))
                .andExpect(status().isForbidden());

        verifyNoInteractions(ticketAiService);
    }

    private RequestPostProcessor authenticatedJwt(UUID tenantId, UUID userId, String role) {
        return jwt()
                .jwt(token -> token
                        .subject(userId.toString())
                        .claim("tenantId", tenantId.toString()))
                .authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }

    private TicketAiAnalysisResponse response(UUID ticketId, AiReviewStatus reviewStatus) {
        Instant now = Instant.now();
        return new TicketAiAnalysisResponse(
                UUID.randomUUID(),
                ticketId,
                null,
                null,
                null,
                "Analysis summary",
                "Analysis reason",
                List.of("Inspect logs"),
                AiAnalysisStatus.COMPLETED,
                reviewStatus,
                "model",
                now,
                now,
                List.of()
        );
    }
}
