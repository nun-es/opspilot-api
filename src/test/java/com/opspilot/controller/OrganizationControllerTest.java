package com.opspilot.controller;

import com.opspilot.config.SecurityConfig;
import com.opspilot.dto.request.CreateOrganizationRequest;
import com.opspilot.dto.response.CreateOrganizationResponse;
import com.opspilot.dto.response.TenantResponse;
import com.opspilot.exception.OrganizationAlreadyExistsException;
import com.opspilot.service.OrganizationService;
import com.opspilot.testdata.OrganizationTestData;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.UUID;

import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(OrganizationController.class)
@Import(SecurityConfig.class)
class OrganizationControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private OrganizationService organizationService;

    @MockitoBean
    private UserDetailsService userDetailsService;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Test
    void shouldCreateOrganization() throws Exception {
        // Arrange
        CreateOrganizationRequest request =
                OrganizationTestData.validRequest();

        CreateOrganizationResponse expectedResponse =
                OrganizationTestData.validResponse();

        when(organizationService.createOrganization(request))
                .thenReturn(expectedResponse);

        // Act + Assert
        mockMvc.perform(
                        post("/api/v1/organizations")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(request))
                ).andExpect(status().isCreated())
                .andExpect(jsonPath("$.organization.name")
                        .value("Nunes Tecnologia"))
                .andExpect(jsonPath("$.admin.email")
                        .value("igor@email.com"));
    }

    @Test
    void shouldReturnBadRequestWhenRequestIsInvalid() throws Exception {
        CreateOrganizationRequest request =
                new CreateOrganizationRequest(
                        "",
                        "",
                        "email-invalido",
                        "123"
                );

        mockMvc.perform(
                        post("/api/v1/organizations")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(request))
                )
                .andExpect(status().isBadRequest());
    }
    @Test
    void shouldReturnConflictWhenOrganizationAlreadyExists() throws Exception {
        CreateOrganizationRequest request =
                OrganizationTestData.validRequest();

        when(organizationService.createOrganization(request))
                .thenThrow(
                        new OrganizationAlreadyExistsException(
                                "Organization already exists"
                        )
                );

        mockMvc.perform(
                        post("/api/v1/organizations")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(request))
                )
                .andExpect(status().isConflict());
    }

    @Test
    void shouldAllowAdminAndManagerToReadOnlyOwnOrganization() throws Exception {
        UUID tenantId = UUID.randomUUID();
        TenantResponse response = new TenantResponse(tenantId, "Minha empresa", "minha-empresa", Instant.now(), Instant.now());
        when(organizationService.findCurrent(tenantId)).thenReturn(response);
        for (String role : new String[]{"ADMIN", "MANAGER"}) {
            mockMvc.perform(get("/api/v1/organizations/me").with(organizationJwt(tenantId, role)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.name").value("Minha empresa"))
                    .andExpect(jsonPath("$.slug").value("minha-empresa"));
        }
        verify(organizationService, org.mockito.Mockito.times(2)).findCurrent(tenantId);
    }

    @Test
    void shouldOnlyAllowAdminToUpdateOwnOrganization() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID otherTenantId = UUID.randomUUID();
        TenantResponse response = new TenantResponse(tenantId, "Novo nome", "original", Instant.now(), Instant.now());
        when(organizationService.updateCurrent(tenantId,
                new com.opspilot.dto.request.UpdateOrganizationRequest("Novo nome"))).thenReturn(response);
        mockMvc.perform(patch("/api/v1/organizations/me").with(organizationJwt(tenantId, "ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Novo nome\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Novo nome"))
                .andExpect(jsonPath("$.slug").value("original"));
        verify(organizationService).updateCurrent(tenantId,
                new com.opspilot.dto.request.UpdateOrganizationRequest("Novo nome"));
        for (String role : new String[]{"MANAGER", "AGENT", "CUSTOMER"}) {
            mockMvc.perform(patch("/api/v1/organizations/me").with(organizationJwt(otherTenantId, role))
                            .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Outro nome\"}"))
                    .andExpect(status().isForbidden());
        }
        for (String role : new String[]{"AGENT", "CUSTOMER"}) {
            mockMvc.perform(get("/api/v1/organizations/me").with(organizationJwt(otherTenantId, role)))
                    .andExpect(status().isForbidden());
        }
        verifyNoMoreInteractions(organizationService);
    }

    @Test
    void shouldRejectInvalidNameAndImmutableFields() throws Exception {
        UUID tenantId = UUID.randomUUID();
        for (String body : new String[]{"{}", "{\"name\":\"   \"}",
                "{\"name\":\"" + "x".repeat(151) + "\"}"}) {
            mockMvc.perform(patch("/api/v1/organizations/me").with(organizationJwt(tenantId, "ADMIN"))
                            .contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest());
        }
        verifyNoMoreInteractions(organizationService);
    }

    @Test
    void shouldIgnoreAnotherTenantIdAndSlugInRequest() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID otherTenantId = UUID.randomUUID();
        TenantResponse response = new TenantResponse(tenantId, "Valid", "fixed-slug", Instant.now(), Instant.now());
        when(organizationService.updateCurrent(tenantId,
                new com.opspilot.dto.request.UpdateOrganizationRequest("Valid"))).thenReturn(response);
        mockMvc.perform(patch("/api/v1/organizations/me").with(organizationJwt(tenantId, "ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Valid\",\"slug\":\"changed\",\"id\":\"" + otherTenantId + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(tenantId.toString()))
                .andExpect(jsonPath("$.slug").value("fixed-slug"));
        verify(organizationService).updateCurrent(tenantId,
                new com.opspilot.dto.request.UpdateOrganizationRequest("Valid"));
    }

    private static org.springframework.test.web.servlet.request.RequestPostProcessor organizationJwt(UUID tenantId, String role) {
        return jwt().jwt(token -> token.subject(UUID.randomUUID().toString()).claim("tenantId", tenantId.toString()))
                .authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }
}
