package com.opspilot.controller;

import com.opspilot.config.SecurityConfig;
import com.opspilot.dto.request.RequestUploadAttachmentRequest;
import com.opspilot.dto.response.PresignedUploadResponse;
import com.opspilot.dto.response.TicketAttachmentResponse;
import com.opspilot.enums.AttachmentStatus;
import com.opspilot.exception.InvalidAttachmentStateException;
import com.opspilot.exception.TicketAttachmentNotFoundException;
import com.opspilot.exception.TicketNotFoundException;
import com.opspilot.service.TicketAttachmentService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tools.jackson.databind.ObjectMapper;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(
        controllers = TicketAttachmentController.class,
        properties = "opspilot.aws.s3.enabled=true"
)
@Import(SecurityConfig.class)
class TicketAttachmentControllerTest {

    private static final String BASE_URL = "/api/v1/tickets/{ticketId}/attachments";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private TicketAttachmentService attachmentService;
    @MockitoBean
    private UserDetailsService userDetailsService;
    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Test
    void shouldRequestUploadUsingTenantAndUserFromJwt() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        UUID attachmentId = UUID.randomUUID();
        RequestUploadAttachmentRequest request = new RequestUploadAttachmentRequest(
                "screenshot.png", "image/png", 1024L);
        when(attachmentService.requestUpload(ticketId, tenantId, userId, request))
                .thenReturn(new PresignedUploadResponse(
                        attachmentId, "tickets/key", "https://bucket.example/upload"));

        mockMvc.perform(post(BASE_URL, ticketId)
                        .with(authenticatedJwt(tenantId, userId, "CUSTOMER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.attachmentId").value(attachmentId.toString()))
                .andExpect(jsonPath("$.storageKey").value("tickets/key"))
                .andExpect(jsonPath("$.uploadUrl").value("https://bucket.example/upload"));

        verify(attachmentService).requestUpload(ticketId, tenantId, userId, request);
    }

    @Test
    void shouldRejectInvalidUploadRequest() throws Exception {
        mockMvc.perform(post(BASE_URL, UUID.randomUUID())
                        .with(authenticatedJwt(UUID.randomUUID(), UUID.randomUUID(), "AGENT"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "originalFilename": " ",
                                  "contentType": "",
                                  "sizeBytes": 0
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[?(@.field == 'originalFilename')]").exists())
                .andExpect(jsonPath("$.errors[?(@.field == 'contentType')]").exists())
                .andExpect(jsonPath("$.errors[?(@.field == 'sizeBytes')]").exists());

        verifyNoInteractions(attachmentService);
    }

    @Test
    void shouldRejectUploadRequestWithoutSize() throws Exception {
        mockMvc.perform(post(BASE_URL, UUID.randomUUID())
                        .with(authenticatedJwt(UUID.randomUUID(), UUID.randomUUID(), "AGENT"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "originalFilename": "a.png",
                                  "contentType": "image/png"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[?(@.field == 'sizeBytes')]").exists());

        verifyNoInteractions(attachmentService);
    }

    @Test
    void shouldReturnNotFoundWhenTicketDoesNotExist() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        RequestUploadAttachmentRequest request = new RequestUploadAttachmentRequest(
                "a.png", "image/png", 10L);
        when(attachmentService.requestUpload(ticketId, tenantId, userId, request))
                .thenThrow(new TicketNotFoundException());

        mockMvc.perform(post(BASE_URL, ticketId)
                        .with(authenticatedJwt(tenantId, userId, "AGENT"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
    }

    @Test
    void shouldReturnForbiddenWhenUserCannotModifyTicket() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        RequestUploadAttachmentRequest request = new RequestUploadAttachmentRequest(
                "a.png", "image/png", 10L);
        when(attachmentService.requestUpload(ticketId, tenantId, userId, request))
                .thenThrow(new AccessDeniedException("Ticket access denied"));

        mockMvc.perform(post(BASE_URL, ticketId)
                        .with(authenticatedJwt(tenantId, userId, "CUSTOMER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
    }

    @Test
    void shouldConfirmUploadAndReturnNoContent() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        UUID attachmentId = UUID.randomUUID();

        mockMvc.perform(post(BASE_URL + "/{attachmentId}/confirm", ticketId, attachmentId)
                        .with(authenticatedJwt(tenantId, userId, "AGENT")))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));

        verify(attachmentService).confirmUpload(ticketId, attachmentId, tenantId, userId);
    }

    @Test
    void shouldReturnNotFoundWhenConfirmingUnknownAttachment() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        UUID attachmentId = UUID.randomUUID();
        doThrow(new TicketAttachmentNotFoundException())
                .when(attachmentService)
                .confirmUpload(ticketId, attachmentId, tenantId, userId);

        mockMvc.perform(post(BASE_URL + "/{attachmentId}/confirm", ticketId, attachmentId)
                        .with(authenticatedJwt(tenantId, userId, "AGENT")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
    }

    @Test
    void shouldReturnConflictWhenAttachmentStateIsInvalid() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        UUID attachmentId = UUID.randomUUID();
        doThrow(new InvalidAttachmentStateException("Uploaded file size does not match"))
                .when(attachmentService)
                .confirmUpload(ticketId, attachmentId, tenantId, userId);

        mockMvc.perform(post(BASE_URL + "/{attachmentId}/confirm", ticketId, attachmentId)
                        .with(authenticatedJwt(tenantId, userId, "AGENT")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_ATTACHMENT_STATE"))
                .andExpect(jsonPath("$.detail").value("Uploaded file size does not match"));
    }

    @Test
    void shouldListAttachmentsInsideJwtTenant() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        UUID attachmentId = UUID.randomUUID();
        when(attachmentService.listAttachments(ticketId, tenantId))
                .thenReturn(List.of(new TicketAttachmentResponse(
                        attachmentId, "screenshot.png", "image/png", 1024L,
                        AttachmentStatus.UPLOADED, OffsetDateTime.now())));

        mockMvc.perform(get(BASE_URL, ticketId)
                        .with(authenticatedJwt(tenantId, UUID.randomUUID(), "MANAGER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(attachmentId.toString()))
                .andExpect(jsonPath("$[0].originalFilename").value("screenshot.png"))
                .andExpect(jsonPath("$[0].contentType").value("image/png"))
                .andExpect(jsonPath("$[0].sizeBytes").value(1024))
                .andExpect(jsonPath("$[0].status").value("UPLOADED"))
                .andExpect(jsonPath("$[0].storageKey").doesNotExist());

        verify(attachmentService).listAttachments(ticketId, tenantId);
    }

    @Test
    void shouldRequireAuthentication() throws Exception {
        UUID ticketId = UUID.randomUUID();

        mockMvc.perform(get(BASE_URL, ticketId))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post(BASE_URL, ticketId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post(BASE_URL + "/{attachmentId}/confirm", ticketId, UUID.randomUUID()))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(attachmentService);
    }

    private RequestPostProcessor authenticatedJwt(UUID tenantId, UUID userId, String role) {
        return jwt()
                .jwt(token -> token
                        .subject(userId.toString())
                        .claim("tenantId", tenantId.toString()))
                .authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }
}
