package com.opspilot.controller;

import com.opspilot.config.SecurityConfig;
import com.opspilot.dto.response.DashboardOverviewResponse;
import com.opspilot.dto.response.DashboardSlaResponse;
import com.opspilot.dto.response.DashboardTeamsResponse;
import com.opspilot.dto.response.DashboardTrendsResponse;
import com.opspilot.enums.TicketPriority;
import com.opspilot.exception.InvalidDashboardFilterException;
import com.opspilot.exception.TeamNotFoundException;
import com.opspilot.service.DashboardService;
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

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(DashboardController.class)
@Import(SecurityConfig.class)
class DashboardControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private DashboardService dashboardService;
    @MockitoBean
    private UserDetailsService userDetailsService;
    @MockitoBean
    private JwtDecoder jwtDecoder;

    @ParameterizedTest
    @ValueSource(strings = {"ADMIN", "MANAGER"})
    void shouldAllowManagementRolesToAccessAllEndpoints(String role) throws Exception {
        UUID tenantId = UUID.randomUUID();
        stubResponses(tenantId);

        mockMvc.perform(get("/api/v1/dashboard/overview").with(authenticatedJwt(tenantId, role)))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/dashboard/sla").with(authenticatedJwt(tenantId, role)))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/dashboard/teams").with(authenticatedJwt(tenantId, role)))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/dashboard/trends").with(authenticatedJwt(tenantId, role)))
                .andExpect(status().isOk());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "/api/v1/dashboard/overview",
            "/api/v1/dashboard/sla",
            "/api/v1/dashboard/teams",
            "/api/v1/dashboard/trends"
    })
    void shouldRequireAuthenticationForEveryEndpoint(String endpoint) throws Exception {
        mockMvc.perform(get(endpoint))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));

        verifyNoInteractions(dashboardService);
    }

    @Test
    void shouldForbidAgentsAndCustomersFromEveryEndpoint() throws Exception {
        UUID tenantId = UUID.randomUUID();

        for (String role : List.of("AGENT", "CUSTOMER")) {
            for (String endpoint : List.of("overview", "sla", "teams", "trends")) {
                mockMvc.perform(get("/api/v1/dashboard/{endpoint}", endpoint)
                                .with(authenticatedJwt(tenantId, role)))
                        .andExpect(status().isForbidden());
            }
        }

        verifyNoInteractions(dashboardService);
    }

    @Test
    void shouldUseOnlyJwtTenantAndPassAllValidFilters() throws Exception {
        UUID jwtTenantId = UUID.randomUUID();
        UUID queryTenantId = UUID.randomUUID();
        UUID teamId = UUID.randomUUID();
        LocalDate from = LocalDate.of(2026, 9, 1);
        LocalDate to = LocalDate.of(2026, 9, 30);
        when(dashboardService.overview(jwtTenantId, from, to, teamId, TicketPriority.HIGH))
                .thenReturn(new DashboardOverviewResponse(
                        from, to, teamId, TicketPriority.HIGH, 1, 1, 0, 0, 0, 0, null
                ));

        mockMvc.perform(get("/api/v1/dashboard/overview")
                        .with(authenticatedJwt(jwtTenantId, "ADMIN"))
                        .param("tenantId", queryTenantId.toString())
                        .param("from", "2026-09-01")
                        .param("to", "2026-09-30")
                        .param("teamId", teamId.toString())
                        .param("priority", "HIGH"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.from").value("2026-09-01"))
                .andExpect(jsonPath("$.priority").value("HIGH"));

        verify(dashboardService).overview(jwtTenantId, from, to, teamId, TicketPriority.HIGH);
    }

    @Test
    void shouldExposeExpectedJsonStructuresForAllFourEndpoints() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID teamId = UUID.randomUUID();
        LocalDate from = LocalDate.of(2026, 10, 1);
        LocalDate to = LocalDate.of(2026, 10, 20);
        when(dashboardService.overview(tenantId, null, null, null, null)).thenReturn(
                new DashboardOverviewResponse(from, to, null, null, 10, 4, 2, 1, 5, 4,
                        new BigDecimal("80.00")));
        when(dashboardService.sla(tenantId, null, null, null, null)).thenReturn(
                new DashboardSlaResponse(from, to, null, null, 8, 6, new BigDecimal("75.00"),
                        5, 4, new BigDecimal("80.00"), 2, 1));
        when(dashboardService.teams(tenantId, null, null, null, null)).thenReturn(
                new DashboardTeamsResponse(from, to, null, null, List.of(
                        new DashboardTeamsResponse.TeamMetrics(teamId, "Platform", 10, 4, 2, 1,
                                5, 4, new BigDecimal("80.00")))));
        when(dashboardService.trends(tenantId, null, null, null, null)).thenReturn(
                new DashboardTrendsResponse(from, to, null, null, List.of(
                        new DashboardTrendsResponse.DailyTrend(from, 3, 2))));

        RequestPostProcessor authentication = authenticatedJwt(tenantId, "MANAGER");
        mockMvc.perform(get("/api/v1/dashboard/overview").with(authentication))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalTickets").value(10))
                .andExpect(jsonPath("$.activeTickets").value(4))
                .andExpect(jsonPath("$.atRiskTickets").value(2))
                .andExpect(jsonPath("$.breachedTickets").value(1))
                .andExpect(jsonPath("$.resolutionSlaCompliancePercent").value(80.00));
        mockMvc.perform(get("/api/v1/dashboard/sla").with(authentication))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.firstResponseCompleted").value(8))
                .andExpect(jsonPath("$.firstResponseCompliancePercent").value(75.00))
                .andExpect(jsonPath("$.resolutionOverdue").value(1));
        mockMvc.perform(get("/api/v1/dashboard/teams").with(authentication))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.teams[0].teamId").value(teamId.toString()))
                .andExpect(jsonPath("$.teams[0].teamName").value("Platform"))
                .andExpect(jsonPath("$.teams[0].resolutionCompliancePercent").value(80.00));
        mockMvc.perform(get("/api/v1/dashboard/trends").with(authentication))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.days[0].day").value("2026-10-01"))
                .andExpect(jsonPath("$.days[0].createdTickets").value(3))
                .andExpect(jsonPath("$.days[0].resolvedTickets").value(2));
    }

    @Test
    void shouldReturnBadRequestForMalformedQueryParametersBeforeServiceInvocation() throws Exception {
        UUID tenantId = UUID.randomUUID();

        mockMvc.perform(get("/api/v1/dashboard/overview")
                        .with(authenticatedJwt(tenantId, "ADMIN"))
                        .param("from", "20-10-2026"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/dashboard/sla")
                        .with(authenticatedJwt(tenantId, "ADMIN"))
                        .param("priority", "URGENT"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/dashboard/teams")
                        .with(authenticatedJwt(tenantId, "ADMIN"))
                        .param("teamId", "not-a-uuid"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(dashboardService);
    }

    @Test
    void shouldReturnBadRequestForInvalidDateRange() throws Exception {
        UUID tenantId = UUID.randomUUID();
        LocalDate from = LocalDate.of(2026, 10, 20);
        LocalDate to = LocalDate.of(2026, 10, 1);
        when(dashboardService.trends(tenantId, from, to, null, null))
                .thenThrow(new InvalidDashboardFilterException("Invalid date range: use from <= to and up to 366 days"));

        mockMvc.perform(get("/api/v1/dashboard/trends")
                        .with(authenticatedJwt(tenantId, "MANAGER"))
                        .param("from", "2026-10-20")
                        .param("to", "2026-10-01"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Invalid dashboard filter"))
                .andExpect(jsonPath("$.code").value("INVALID_DASHBOARD_FILTER"));
    }

    @Test
    void shouldNotReportUnrelatedIllegalArgumentAsInvalidFilter() throws Exception {
        UUID tenantId = UUID.randomUUID();
        when(dashboardService.trends(tenantId, null, null, null, null))
                .thenThrow(new IllegalArgumentException("unexpected programming error"));

        mockMvc.perform(get("/api/v1/dashboard/trends")
                        .with(authenticatedJwt(tenantId, "MANAGER")))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"));
    }

    @Test
    void shouldReturnNotFoundWithoutExposingWhetherTeamBelongsToAnotherTenant() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID foreignTeamId = UUID.randomUUID();
        when(dashboardService.overview(tenantId, null, null, foreignTeamId, null))
                .thenThrow(new TeamNotFoundException());

        mockMvc.perform(get("/api/v1/dashboard/overview")
                        .with(authenticatedJwt(tenantId, "ADMIN"))
                        .param("teamId", foreignTeamId.toString()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"))
                .andExpect(jsonPath("$.detail").value("Team not found"));
    }

    private void stubResponses(UUID tenantId) {
        when(dashboardService.overview(tenantId, null, null, null, null)).thenReturn(overview(tenantId));
        when(dashboardService.sla(tenantId, null, null, null, null)).thenReturn(sla());
        when(dashboardService.teams(tenantId, null, null, null, null)).thenReturn(teams());
        when(dashboardService.trends(tenantId, null, null, null, null)).thenReturn(trends());
    }

    private DashboardOverviewResponse overview(UUID ignoredTenantId) {
        return new DashboardOverviewResponse(
                LocalDate.of(2026, 10, 1), LocalDate.of(2026, 10, 20), null, null,
                1, 1, 0, 0, 0, 0, null
        );
    }

    private DashboardSlaResponse sla() {
        return new DashboardSlaResponse(
                LocalDate.of(2026, 10, 1), LocalDate.of(2026, 10, 20), null, null,
                0, 0, null, 0, 0, null, 0, 0
        );
    }

    private DashboardTeamsResponse teams() {
        return new DashboardTeamsResponse(
                LocalDate.of(2026, 10, 1), LocalDate.of(2026, 10, 20), null, null, List.of()
        );
    }

    private DashboardTrendsResponse trends() {
        return new DashboardTrendsResponse(
                LocalDate.of(2026, 10, 1), LocalDate.of(2026, 10, 20), null, null, List.of()
        );
    }

    private RequestPostProcessor authenticatedJwt(UUID tenantId, String role) {
        return jwt()
                .jwt(token -> token.claim("tenantId", tenantId.toString()))
                .authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }
}
