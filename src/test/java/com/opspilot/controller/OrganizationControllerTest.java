package com.opspilot.controller;

import com.opspilot.config.SecurityConfig;
import com.opspilot.dto.request.CreateOrganizationRequest;
import com.opspilot.dto.response.CreateOrganizationResponse;
import com.opspilot.exception.OrganizationAlreadyExistsException;
import com.opspilot.service.OrganizationService;
import com.opspilot.testdata.OrganizationTestData;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;

import static org.mockito.Mockito.when;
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
}
