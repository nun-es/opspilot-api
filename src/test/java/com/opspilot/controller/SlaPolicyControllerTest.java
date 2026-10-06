package com.opspilot.controller;

import com.opspilot.config.SecurityConfig;
import com.opspilot.dto.request.SlaPolicyRequest;
import com.opspilot.dto.response.SlaPolicyResponse;
import com.opspilot.enums.TicketPriority;
import com.opspilot.mapper.SlaPolicyMapper;
import com.opspilot.model.ManagedService;
import com.opspilot.model.SlaPolicy;
import com.opspilot.model.Tenant;
import com.opspilot.repository.ManagedServiceRepository;
import com.opspilot.repository.SlaPolicyRepository;
import com.opspilot.repository.TenantRepository;
import com.opspilot.service.SlaPolicyService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(SlaPolicyController.class)
@Import({SecurityConfig.class, SlaPolicyService.class})
class SlaPolicyControllerTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private SlaPolicyRepository slaPolicyRepository;
    @MockitoBean
    private ManagedServiceRepository managedServiceRepository;
    @MockitoBean
    private TenantRepository tenantRepository;
    @MockitoBean
    private SlaPolicyMapper slaPolicyMapper;
    @MockitoBean
    private UserDetailsService userDetailsService;
    @MockitoBean
    private JwtDecoder jwtDecoder;

    @ParameterizedTest
    @ValueSource(strings = {"ADMIN", "MANAGER"})
    void shouldCreateSlaPolicyForAuthorizedRolesUsingTenantClaim(String role) throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID policyId = UUID.randomUUID();
        UUID managedServiceId = UUID.randomUUID();
        Tenant tenant = new Tenant("Tenant", "sla-create");
        SlaPolicyRequest request = request(
                managedServiceId, "Critical", TicketPriority.CRITICAL, 15, 240
        );
        ManagedService managedService = managedService(tenant, managedServiceId);
        when(tenantRepository.findById(tenantId)).thenReturn(Optional.of(tenant));
        when(managedServiceRepository.findByIdAndTenantId(managedServiceId, tenantId))
                .thenReturn(Optional.of(managedService));
        when(slaPolicyRepository.save(any(SlaPolicy.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(slaPolicyMapper.toResponse(any(SlaPolicy.class))).thenReturn(
                response(
                        policyId,
                        managedServiceId,
                        "Critical",
                        TicketPriority.CRITICAL,
                        15,
                        240,
                        true
                )
        );

        mockMvc.perform(post("/api/v1/sla-policies")
                        .with(authenticatedJwt(tenantId, role))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(policyId.toString()))
                .andExpect(jsonPath("$.managedServiceId").value(managedServiceId.toString()))
                .andExpect(jsonPath("$.name").value("Critical"))
                .andExpect(jsonPath("$.priority").value("CRITICAL"))
                .andExpect(jsonPath("$.active").value(true));

        verify(tenantRepository).findById(tenantId);
    }

    @Test
    void shouldListSlaPoliciesFromJwtTenant() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID managedServiceId = UUID.randomUUID();
        List<SlaPolicy> policies = List.of(org.mockito.Mockito.mock(SlaPolicy.class));
        when(tenantRepository.findById(tenantId)).thenReturn(Optional.of(new Tenant("Tenant", "sla-list-http")));
        when(slaPolicyRepository.findAllByTenantId(tenantId)).thenReturn(policies);
        when(slaPolicyMapper.toResponseList(policies)).thenReturn(List.of(
                response(
                        UUID.randomUUID(), managedServiceId, "High", TicketPriority.HIGH, 30, 480, true
                )
        ));

        mockMvc.perform(get("/api/v1/sla-policies")
                        .with(authenticatedJwt(tenantId, "AGENT")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("High"));

        verify(slaPolicyRepository).findAllByTenantId(tenantId);
    }

    @Test
    void shouldFindSlaPolicyInsideJwtTenant() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID policyId = UUID.randomUUID();
        UUID managedServiceId = UUID.randomUUID();
        SlaPolicy policy = org.mockito.Mockito.mock(SlaPolicy.class);
        when(slaPolicyRepository.findByIdAndTenantId(policyId, tenantId))
                .thenReturn(Optional.of(policy));
        when(slaPolicyMapper.toResponse(policy)).thenReturn(
                response(policyId, managedServiceId, "High", TicketPriority.HIGH, 30, 480, true)
        );

        mockMvc.perform(get("/api/v1/sla-policies/{slaPolicyId}", policyId)
                        .with(authenticatedJwt(tenantId, "CUSTOMER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(policyId.toString()));

        verify(slaPolicyRepository).findByIdAndTenantId(policyId, tenantId);
    }

    @Test
    void shouldUpdateSlaPolicy() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID policyId = UUID.randomUUID();
        UUID managedServiceId = UUID.randomUUID();
        SlaPolicyRequest request = request(
                managedServiceId, "Urgent", TicketPriority.CRITICAL, 10, 120
        );
        SlaPolicy policy = org.mockito.Mockito.mock(SlaPolicy.class);
        when(policy.getManagedServiceId()).thenReturn(managedServiceId);
        when(slaPolicyRepository.findByIdAndTenantId(policyId, tenantId))
                .thenReturn(Optional.of(policy));
        when(slaPolicyMapper.toResponse(policy)).thenReturn(
                response(policyId, managedServiceId, "Urgent", TicketPriority.CRITICAL, 10, 120, true)
        );

        mockMvc.perform(put("/api/v1/sla-policies/{slaPolicyId}", policyId)
                        .with(authenticatedJwt(tenantId, "MANAGER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Urgent"))
                .andExpect(jsonPath("$.firstResponseMinutes").value(10))
                .andExpect(jsonPath("$.resolutionMinutes").value(120));

        verify(policy).update("Urgent", TicketPriority.CRITICAL, 10, 120);
    }

    @Test
    void shouldDeleteSlaPolicy() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID policyId = UUID.randomUUID();
        SlaPolicy policy = org.mockito.Mockito.mock(SlaPolicy.class);
        when(slaPolicyRepository.findByIdAndTenantId(policyId, tenantId))
                .thenReturn(Optional.of(policy));

        mockMvc.perform(delete("/api/v1/sla-policies/{slaPolicyId}", policyId)
                        .with(authenticatedJwt(tenantId, "ADMIN")))
                .andExpect(status().isNoContent());

        verify(slaPolicyRepository).delete(policy);
    }

    @Test
    void shouldReturnNotFoundForUnknownSlaPolicy() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID policyId = UUID.randomUUID();
        when(slaPolicyRepository.findByIdAndTenantId(policyId, tenantId))
                .thenReturn(Optional.empty());

        mockMvc.perform(get("/api/v1/sla-policies/{slaPolicyId}", policyId)
                        .with(authenticatedJwt(tenantId, "AGENT")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("SLA Policy not found"));
    }

    @Test
    void shouldReturnNotFoundWhenManagedServiceIsOutsideJwtTenant() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID managedServiceId = UUID.randomUUID();
        SlaPolicyRequest request = request(
                managedServiceId, "High", TicketPriority.HIGH, 30, 480
        );
        when(tenantRepository.findById(tenantId))
                .thenReturn(Optional.of(new Tenant("Tenant", "sla-foreign-http")));
        when(managedServiceRepository.findByIdAndTenantId(managedServiceId, tenantId))
                .thenReturn(Optional.empty());

        mockMvc.perform(post("/api/v1/sla-policies")
                        .with(authenticatedJwt(tenantId, "ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Managed Service not found"));

        verify(slaPolicyRepository, never()).save(any());
    }

    @Test
    void shouldReturnConflictForDuplicateServicePriority() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID managedServiceId = UUID.randomUUID();
        Tenant tenant = new Tenant("Tenant", "sla-duplicate-http");
        ManagedService managedService = managedService(tenant, managedServiceId);
        SlaPolicyRequest request = request(
                managedServiceId, "High", TicketPriority.HIGH, 30, 480
        );
        when(tenantRepository.findById(tenantId)).thenReturn(Optional.of(tenant));
        when(managedServiceRepository.findByIdAndTenantId(managedServiceId, tenantId))
                .thenReturn(Optional.of(managedService));
        when(slaPolicyRepository.existsByTenantIdAndManagedServiceIdAndPriority(
                tenantId, managedServiceId, TicketPriority.HIGH
        )).thenReturn(true);

        mockMvc.perform(post("/api/v1/sla-policies")
                        .with(authenticatedJwt(tenantId, "ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(
                        "An SLA policy already exists for this managed service and priority"
                ));

        verify(slaPolicyRepository, never()).save(any());
    }

    @Test
    void shouldRejectInvalidPayloadsAndInvalidTimeRange() throws Exception {
        UUID tenantId = UUID.randomUUID();

        mockMvc.perform(post("/api/v1/sla-policies")
                        .with(authenticatedJwt(tenantId, "ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": " ",
                                  "priority": null,
                                  "firstResponseMinutes": 0,
                                  "resolutionMinutes": -1
                                }
                                """))
                .andExpect(status().isBadRequest());

        UUID managedServiceId = UUID.randomUUID();
        Tenant tenant = new Tenant("Tenant", "sla-invalid-http");
        ManagedService managedService = managedService(tenant, managedServiceId);
        when(tenantRepository.findById(tenantId)).thenReturn(Optional.of(tenant));
        when(managedServiceRepository.findByIdAndTenantId(managedServiceId, tenantId))
                .thenReturn(Optional.of(managedService));

        mockMvc.perform(post("/api/v1/sla-policies")
                        .with(authenticatedJwt(tenantId, "ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "managedServiceId": "%s",
                                  "name": "Invalid range",
                                  "priority": "HIGH",
                                  "firstResponseMinutes": 120,
                                  "resolutionMinutes": 60
                                }
                                """.formatted(managedServiceId)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Invalid SLA policy"))
                .andExpect(jsonPath("$.detail").value(
                        "Resolution time cannot be shorter than first response time"
                ));

        verify(slaPolicyRepository, never()).save(any());
        verifyNoInteractions(slaPolicyMapper);
    }

    @Test
    void shouldRequireAuthentication() throws Exception {
        mockMvc.perform(get("/api/v1/sla-policies"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void shouldForbidRoleWithoutWritePermission() throws Exception {
        UUID tenantId = UUID.randomUUID();
        SlaPolicyRequest request = request(
                UUID.randomUUID(), "High", TicketPriority.HIGH, 30, 480
        );

        mockMvc.perform(post("/api/v1/sla-policies")
                        .with(authenticatedJwt(tenantId, "AGENT"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isForbidden());

        mockMvc.perform(put("/api/v1/sla-policies/{slaPolicyId}", UUID.randomUUID())
                        .with(authenticatedJwt(tenantId, "CUSTOMER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isForbidden());

        mockMvc.perform(delete("/api/v1/sla-policies/{slaPolicyId}", UUID.randomUUID())
                        .with(authenticatedJwt(tenantId, "AGENT")))
                .andExpect(status().isForbidden());

        verifyNoInteractions(
                tenantRepository, managedServiceRepository, slaPolicyRepository, slaPolicyMapper
        );
    }

    private RequestPostProcessor authenticatedJwt(UUID tenantId, String role) {
        return jwt()
                .jwt(token -> token.claim("tenantId", tenantId.toString()))
                .authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }

    private SlaPolicyRequest request(
            UUID managedServiceId,
            String name,
            TicketPriority priority,
            int firstResponseMinutes,
            int resolutionMinutes
    ) {
        return new SlaPolicyRequest(
                managedServiceId, name, priority, firstResponseMinutes, resolutionMinutes
        );
    }

    private SlaPolicyResponse response(
            UUID id,
            UUID managedServiceId,
            String name,
            TicketPriority priority,
            int firstResponseMinutes,
            int resolutionMinutes,
            boolean active
    ) {
        return new SlaPolicyResponse(
                id,
                managedServiceId,
                name,
                priority,
                firstResponseMinutes,
                resolutionMinutes,
                active,
                Instant.now(),
                Instant.now()
        );
    }

    private ManagedService managedService(Tenant tenant, UUID managedServiceId) {
        ManagedService managedService = org.mockito.Mockito.mock(ManagedService.class);
        when(managedService.getId()).thenReturn(managedServiceId);
        when(managedService.getTenant()).thenReturn(tenant);
        return managedService;
    }
}
