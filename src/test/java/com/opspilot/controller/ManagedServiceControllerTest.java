package com.opspilot.controller;

import com.opspilot.config.SecurityConfig;
import com.opspilot.dto.request.ManagedServiceRequest;
import com.opspilot.dto.request.ManagedServiceStatusRequest;
import com.opspilot.dto.response.ManagedServiceResponse;
import com.opspilot.enums.ServiceStatus;
import com.opspilot.mapper.ManagedServiceMapper;
import com.opspilot.model.ManagedService;
import com.opspilot.model.Tenant;
import com.opspilot.repository.ManagedServiceRepository;
import com.opspilot.repository.TenantRepository;
import com.opspilot.service.ManagedServiceService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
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
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ManagedServiceController.class)
@Import({SecurityConfig.class, ManagedServiceService.class})
class ManagedServiceControllerTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private ManagedServiceRepository managedServiceRepository;
    @MockitoBean
    private TenantRepository tenantRepository;
    @MockitoBean
    private ManagedServiceMapper managedServiceMapper;
    @MockitoBean
    private UserDetailsService userDetailsService;
    @MockitoBean
    private JwtDecoder jwtDecoder;

    @ParameterizedTest
    @ValueSource(strings = {"ADMIN", "MANAGER"})
    void shouldCreateManagedServiceForAuthorizedRolesUsingTenantClaim(String role) throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID serviceId = UUID.randomUUID();
        ManagedServiceRequest request = new ManagedServiceRequest("Payments", "Payment processing");
        ManagedServiceResponse response = response(
                serviceId, request.name(), request.description(), ServiceStatus.ACTIVE
        );
        when(tenantRepository.findById(tenantId)).thenReturn(Optional.of(mock(Tenant.class)));
        when(managedServiceRepository.save(any(ManagedService.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(managedServiceMapper.toResponse(any(ManagedService.class))).thenReturn(response);

        mockMvc.perform(post("/api/v1/services")
                        .with(authenticatedJwt(tenantId, role))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(serviceId.toString()))
                .andExpect(jsonPath("$.name").value("Payments"))
                .andExpect(jsonPath("$.status").value("ACTIVE"));

        verify(tenantRepository).findById(tenantId);
    }

    @Test
    void shouldListManagedServicesFromJwtTenant() throws Exception {
        UUID tenantId = UUID.randomUUID();
        List<ManagedService> services = List.of(mock(ManagedService.class));
        when(tenantRepository.findById(tenantId)).thenReturn(Optional.of(mock(Tenant.class)));
        when(managedServiceRepository.findAllByTenantId(tenantId)).thenReturn(services);
        when(managedServiceMapper.toResponseList(services)).thenReturn(List.of(
                response(UUID.randomUUID(), "Payments", null, ServiceStatus.ACTIVE)
        ));

        mockMvc.perform(get("/api/v1/services").with(authenticatedJwt(tenantId, "AGENT")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("Payments"));

        verify(managedServiceRepository).findAllByTenantId(tenantId);
    }

    @Test
    void shouldFindManagedServiceInsideJwtTenant() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID serviceId = UUID.randomUUID();
        ManagedService service = mock(ManagedService.class);
        when(managedServiceRepository.findByIdAndTenantId(serviceId, tenantId)).thenReturn(Optional.of(service));
        when(managedServiceMapper.toResponse(service)).thenReturn(
                response(serviceId, "Payments", null, ServiceStatus.ACTIVE)
        );

        mockMvc.perform(get("/api/v1/services/{serviceId}", serviceId)
                        .with(authenticatedJwt(tenantId, "CUSTOMER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(serviceId.toString()));

        verify(managedServiceRepository).findByIdAndTenantId(serviceId, tenantId);
    }

    @Test
    void shouldUpdateManagedService() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID serviceId = UUID.randomUUID();
        ManagedServiceRequest request = new ManagedServiceRequest("Billing", "Billing platform");
        ManagedService service = mock(ManagedService.class);
        when(managedServiceRepository.findByIdAndTenantId(serviceId, tenantId)).thenReturn(Optional.of(service));
        when(managedServiceMapper.toResponse(service)).thenReturn(
                response(serviceId, request.name(), request.description(), ServiceStatus.ACTIVE)
        );

        mockMvc.perform(put("/api/v1/services/{serviceId}", serviceId)
                        .with(authenticatedJwt(tenantId, "MANAGER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Billing"))
                .andExpect(jsonPath("$.description").value("Billing platform"));

        verify(service).update("Billing", "Billing platform");
    }

    @ParameterizedTest
    @EnumSource(ServiceStatus.class)
    void shouldUpdateManagedServiceStatus(ServiceStatus newStatus) throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID serviceId = UUID.randomUUID();
        ManagedService service = mock(ManagedService.class);
        ManagedServiceStatusRequest request = new ManagedServiceStatusRequest(newStatus);
        when(managedServiceRepository.findByIdAndTenantId(serviceId, tenantId)).thenReturn(Optional.of(service));
        when(managedServiceMapper.toResponse(service)).thenReturn(
                response(serviceId, "Payments", null, newStatus)
        );

        mockMvc.perform(patch("/api/v1/services/{serviceId}/status", serviceId)
                        .with(authenticatedJwt(tenantId, "ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(newStatus.name()));

        verify(service).updateStatus(newStatus);
    }

    @Test
    void shouldDeleteManagedService() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID serviceId = UUID.randomUUID();
        ManagedService service = mock(ManagedService.class);
        when(managedServiceRepository.findByIdAndTenantId(serviceId, tenantId)).thenReturn(Optional.of(service));

        mockMvc.perform(delete("/api/v1/services/{serviceId}", serviceId)
                        .with(authenticatedJwt(tenantId, "ADMIN")))
                .andExpect(status().isNoContent());

        verify(managedServiceRepository).delete(service);
    }

    @Test
    void shouldReturnConflictForDuplicateName() throws Exception {
        UUID tenantId = UUID.randomUUID();
        ManagedServiceRequest request = new ManagedServiceRequest("Payments", null);
        when(managedServiceRepository.existsByNameAndTenantId(request.name(), tenantId)).thenReturn(true);

        mockMvc.perform(post("/api/v1/services")
                        .with(authenticatedJwt(tenantId, "ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.title").value("Resource already exists"))
                .andExpect(jsonPath("$.detail").value("Managed Service already exist with this name"));
    }

    @Test
    void shouldReturnNotFoundForUnknownManagedService() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID serviceId = UUID.randomUUID();
        when(managedServiceRepository.findByIdAndTenantId(serviceId, tenantId)).thenReturn(Optional.empty());

        mockMvc.perform(get("/api/v1/services/{serviceId}", serviceId)
                        .with(authenticatedJwt(tenantId, "AGENT")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Managed Service not found"));
    }

    @Test
    void shouldRejectInvalidPayloadsBeforeServiceWork() throws Exception {
        UUID tenantId = UUID.randomUUID();
        ManagedServiceRequest invalidService = new ManagedServiceRequest(" ", "x".repeat(501));

        mockMvc.perform(post("/api/v1/services")
                        .with(authenticatedJwt(tenantId, "ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(invalidService)))
                .andExpect(status().isBadRequest());

        mockMvc.perform(patch("/api/v1/services/{serviceId}/status", UUID.randomUUID())
                        .with(authenticatedJwt(tenantId, "MANAGER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":null}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(patch("/api/v1/services/{serviceId}/status", UUID.randomUUID())
                        .with(authenticatedJwt(tenantId, "MANAGER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"UNKNOWN\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(
                        "Field 'status' has unsupported value 'UNKNOWN'. "
                                + "Allowed values: ACTIVE, INACTIVE, MAINTENANCE"
                ))
                .andExpect(jsonPath("$.code").value("INVALID_FIELD_VALUE"))
                .andExpect(jsonPath("$.errors[0].field").value("status"));

        verifyNoInteractions(tenantRepository, managedServiceRepository, managedServiceMapper);
    }

    @Test
    void shouldRequireAuthentication() throws Exception {
        mockMvc.perform(get("/api/v1/services"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void shouldForbidRoleWithoutWritePermission() throws Exception {
        UUID tenantId = UUID.randomUUID();

        mockMvc.perform(patch("/api/v1/services/{serviceId}/status", UUID.randomUUID())
                        .with(authenticatedJwt(tenantId, "AGENT"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new ManagedServiceStatusRequest(ServiceStatus.INACTIVE)
                        )))
                .andExpect(status().isForbidden());

        mockMvc.perform(delete("/api/v1/services/{serviceId}", UUID.randomUUID())
                        .with(authenticatedJwt(tenantId, "CUSTOMER")))
                .andExpect(status().isForbidden());

        verifyNoInteractions(tenantRepository, managedServiceRepository, managedServiceMapper);
    }

    private RequestPostProcessor authenticatedJwt(UUID tenantId, String role) {
        return jwt()
                .jwt(token -> token.claim("tenantId", tenantId.toString()))
                .authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }

    private ManagedServiceResponse response(
            UUID id,
            String name,
            String description,
            ServiceStatus status
    ) {
        return new ManagedServiceResponse(id, name, description, status, Instant.now(), Instant.now());
    }
}
