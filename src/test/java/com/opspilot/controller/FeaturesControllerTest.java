package com.opspilot.controller;

import com.opspilot.config.SecurityConfig;
import com.opspilot.storage.s3.S3Properties;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(FeaturesController.class)
@Import(SecurityConfig.class)
class FeaturesControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private S3Properties s3Properties;
    @MockitoBean
    private UserDetailsService userDetailsService;
    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Test
    void shouldEnableTicketAttachmentsWhenS3IsEnabled() throws Exception {
        when(s3Properties.enabled()).thenReturn(true);

        mockMvc.perform(get("/api/v1/features").with(authenticatedJwt()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ticketAttachmentsEnabled").value(true));
    }

    @Test
    void shouldDisableTicketAttachmentsWhenS3IsDisabled() throws Exception {
        when(s3Properties.enabled()).thenReturn(false);

        mockMvc.perform(get("/api/v1/features").with(authenticatedJwt()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ticketAttachmentsEnabled").value(false));
    }

    @Test
    void shouldRequireAuthentication() throws Exception {
        mockMvc.perform(get("/api/v1/features"))
                .andExpect(status().isUnauthorized());
    }

    private org.springframework.test.web.servlet.request.RequestPostProcessor authenticatedJwt() {
        return jwt()
                .jwt(token -> token
                        .subject(UUID.randomUUID().toString())
                        .claim("tenantId", UUID.randomUUID().toString()))
                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"));
    }
}
