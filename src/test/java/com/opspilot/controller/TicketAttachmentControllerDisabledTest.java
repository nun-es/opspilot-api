package com.opspilot.controller;

import com.opspilot.config.SecurityConfig;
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
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.UUID;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Sem {@code opspilot.aws.s3.enabled=true}, o controller não é registrado e os
 * endpoints de anexos não existem.
 */
@WebMvcTest(TicketAttachmentController.class)
@Import(SecurityConfig.class)
class TicketAttachmentControllerDisabledTest {

    private static final String BASE_URL = "/api/v1/tickets/{ticketId}/attachments";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private UserDetailsService userDetailsService;
    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Test
    void shouldNotExposeAttachmentEndpointsWhenS3IsDisabled() throws Exception {
        UUID ticketId = UUID.randomUUID();

        mockMvc.perform(get(BASE_URL, ticketId).with(authenticatedJwt()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ENDPOINT_NOT_FOUND"));
        mockMvc.perform(post(BASE_URL, ticketId)
                        .with(authenticatedJwt())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(post(BASE_URL + "/{attachmentId}/confirm", ticketId, UUID.randomUUID())
                        .with(authenticatedJwt()))
                .andExpect(status().isNotFound());
    }

    private RequestPostProcessor authenticatedJwt() {
        return jwt()
                .jwt(token -> token
                        .subject(UUID.randomUUID().toString())
                        .claim("tenantId", UUID.randomUUID().toString()))
                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));
    }
}
