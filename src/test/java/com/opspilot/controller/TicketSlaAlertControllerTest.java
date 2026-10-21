package com.opspilot.controller;

import com.opspilot.config.SecurityConfig;
import com.opspilot.dto.response.TicketSlaAlertResponse;
import com.opspilot.model.TicketSlaAlert;
import com.opspilot.service.TicketSlaAlertService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(TicketSlaAlertController.class)
@Import(SecurityConfig.class)
class TicketSlaAlertControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private TicketSlaAlertService ticketSlaAlertService;
    @MockitoBean
    private UserDetailsService userDetailsService;
    @MockitoBean
    private JwtDecoder jwtDecoder;

    @ParameterizedTest
    @ValueSource(strings = {"ADMIN", "MANAGER"})
    void organizationRolesCanListAllTenantAlerts(String role) throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        TicketSlaAlertResponse response = response();
        org.mockito.Mockito.when(ticketSlaAlertService.findAll(
                        eq(tenantId), eq(userId), eq(true), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(response)));

        mockMvc.perform(get("/api/v1/sla-alerts")
                        .with(authenticatedJwt(tenantId, userId, role)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(response.id().toString()))
                .andExpect(jsonPath("$.content[0].recipientName").value("Operations Manager"))
                .andExpect(jsonPath("$.content[0].failureReason").doesNotExist());

        verify(ticketSlaAlertService).findAll(
                eq(tenantId), eq(userId), eq(true), any(Pageable.class));
    }

    @Test
    void agentQueriesUseAssignmentScope() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID alertId = UUID.randomUUID();
        TicketSlaAlertResponse response = response();
        org.mockito.Mockito.when(ticketSlaAlertService.findById(
                        alertId, tenantId, userId, false))
                .thenReturn(response);

        mockMvc.perform(get("/api/v1/sla-alerts/{alertId}", alertId)
                        .with(authenticatedJwt(tenantId, userId, "AGENT")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(response.id().toString()));

        verify(ticketSlaAlertService).findById(alertId, tenantId, userId, false);
    }

    @Test
    void customerCannotReadAdministrativeSlaAlerts() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();

        mockMvc.perform(get("/api/v1/sla-alerts")
                        .with(authenticatedJwt(tenantId, userId, "CUSTOMER")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));

        mockMvc.perform(get("/api/v1/sla-alerts/{alertId}", UUID.randomUUID())
                        .with(authenticatedJwt(tenantId, userId, "CUSTOMER")))
                .andExpect(status().isForbidden());

        verifyNoInteractions(ticketSlaAlertService);
    }

    @Test
    void unauthenticatedRequestsReturnUnauthorized() throws Exception {
        mockMvc.perform(get("/api/v1/sla-alerts"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));

        verifyNoInteractions(ticketSlaAlertService);
    }

    private RequestPostProcessor authenticatedJwt(UUID tenantId, UUID userId, String role) {
        return jwt()
                .jwt(token -> token
                        .subject(userId.toString())
                        .claim("tenantId", tenantId.toString()))
                .authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }

    private TicketSlaAlertResponse response() {
        Instant now = Instant.now();
        return new TicketSlaAlertResponse(
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                "Operations Manager",
                TicketSlaAlert.Kind.RESOLUTION_BREACH,
                TicketSlaAlert.Status.FAILED,
                now.minusSeconds(60),
                now.minusSeconds(120),
                null,
                now
        );
    }
}
