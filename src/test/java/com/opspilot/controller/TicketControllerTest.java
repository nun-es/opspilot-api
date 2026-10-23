package com.opspilot.controller;

import com.opspilot.config.SecurityConfig;
import com.opspilot.dto.request.CreateTicketRequest;
import com.opspilot.dto.request.ResolveTicketRequest;
import com.opspilot.dto.request.TicketCommentRequest;
import com.opspilot.dto.request.TicketAssigneeRequest;
import com.opspilot.dto.request.TicketPriorityRequest;
import com.opspilot.dto.request.TicketStatusRequest;
import com.opspilot.dto.request.TicketTeamRequest;
import com.opspilot.dto.request.UpdateTicketRequest;
import com.opspilot.dto.response.TicketHistoryResponse;
import com.opspilot.dto.response.TicketCommentResponse;
import com.opspilot.dto.response.TicketResponse;
import com.opspilot.dto.response.TicketSummaryResponse;
import com.opspilot.enums.TicketPriority;
import com.opspilot.enums.TicketStatus;
import com.opspilot.enums.TicketType;
import com.opspilot.exception.InvalidTicketStateException;
import com.opspilot.service.TicketHistoryService;
import com.opspilot.service.TicketCommentService;
import com.opspilot.service.TicketService;
import com.opspilot.service.TicketSlaAlertService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(TicketController.class)
@Import(SecurityConfig.class)
class TicketControllerTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private TicketService ticketService;
    @MockitoBean
    private TicketHistoryService ticketHistoryService;
    @MockitoBean
    private TicketCommentService ticketCommentService;
    @MockitoBean
    private TicketSlaAlertService ticketSlaAlertService;
    @MockitoBean
    private UserDetailsService userDetailsService;
    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Test
    void shouldCreateTicketUsingTenantAndRequesterFromJwt() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID requesterId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        UUID managedServiceId = UUID.randomUUID();
        UUID teamId = UUID.randomUUID();
        UUID slaPolicyId = UUID.randomUUID();
        CreateTicketRequest request = request(managedServiceId, teamId);
        Instant now = Instant.now();
        TicketResponse response = new TicketResponse(
                ticketId,
                request.title(),
                request.description(),
                request.type(),
                request.priority(),
                TicketStatus.OPEN,
                managedServiceId,
                requesterId,
                null,
                teamId,
                slaPolicyId,
                now.plusSeconds(1800),
                now.plusSeconds(900),
                null,
                now.plusSeconds(14400),
                now.plusSeconds(7200),
                null,
                null,
                null,
                now,
                now
        );
        when(ticketService.create(request, tenantId, requesterId)).thenReturn(response);

        mockMvc.perform(post("/api/v1/tickets")
                        .with(authenticatedJwt(tenantId, requesterId, "CUSTOMER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(ticketId.toString()))
                .andExpect(jsonPath("$.managedServiceId").value(managedServiceId.toString()))
                .andExpect(jsonPath("$.requesterId").value(requesterId.toString()))
                .andExpect(jsonPath("$.teamId").value(teamId.toString()))
                .andExpect(jsonPath("$.slaPolicyId").value(slaPolicyId.toString()))
                .andExpect(jsonPath("$.firstResponseWarningAt").value(now.plusSeconds(900).toString()))
                .andExpect(jsonPath("$.resolutionWarningAt").value(now.plusSeconds(7200).toString()))
                .andExpect(jsonPath("$.type").value("INCIDENT"))
                .andExpect(jsonPath("$.priority").value("HIGH"))
                .andExpect(jsonPath("$.status").value("OPEN"));

        verify(ticketService).create(request, tenantId, requesterId);
    }

    @Test
    void shouldRejectInvalidPayload() throws Exception {
        mockMvc.perform(post("/api/v1/tickets")
                        .with(authenticatedJwt(UUID.randomUUID(), UUID.randomUUID(), "CUSTOMER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": " ",
                                  "description": "",
                                  "type": null,
                                  "priority": null
                                }
                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Request validation failed"))
                .andExpect(jsonPath("$.detail").value("Validation failed for 5 fields"))
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors.length()").value(5))
                .andExpect(jsonPath("$.errors[0].field").value("description"))
                .andExpect(jsonPath("$.errors[0].message").value("must not be blank"))
                .andExpect(jsonPath("$.errors[1].field").value("managedServiceId"))
                .andExpect(jsonPath("$.errors[1].message").value("must not be null"))
                .andExpect(jsonPath("$.errors[2].field").value("priority"))
                .andExpect(jsonPath("$.errors[3].field").value("title"))
                .andExpect(jsonPath("$.errors[4].field").value("type"));

        verifyNoInteractions(ticketService);
    }

    @Test
    void shouldRequireAuthentication() throws Exception {
        mockMvc.perform(post("/api/v1/tickets")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                request(UUID.randomUUID(), UUID.randomUUID())
                        )))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(ticketService);
    }

    @Test
    void shouldDescribeInvalidTicketIdentifier() throws Exception {
        mockMvc.perform(get("/api/v1/tickets/not-a-uuid")
                        .with(authenticatedJwt(
                                UUID.randomUUID(),
                                UUID.randomUUID(),
                                "AGENT"
                        )))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Invalid request"))
                .andExpect(jsonPath("$.detail").value(
                        "Field 'ticketId' must be a valid UUID"
                ))
                .andExpect(jsonPath("$.code").value("INVALID_FIELD_VALUE"))
                .andExpect(jsonPath("$.errors[0].field").value("ticketId"));

        verifyNoInteractions(ticketService);
    }

    @Test
    void shouldReturnTraceableErrorWithoutExposingInternalCause() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID requesterId = UUID.randomUUID();
        when(ticketService.findPage(eq(tenantId), eq(null), eq(null), eq(null), eq(null), eq("created-desc"), eq(PageRequest.of(0, 10))))
                .thenThrow(new RuntimeException("sensitive database details"));

        mockMvc.perform(get("/api/v1/tickets")
                        .with(authenticatedJwt(tenantId, requesterId, "AGENT")))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.title").value("Internal server error"))
                .andExpect(jsonPath("$.detail").value(
                        "An unexpected error occurred. Contact support with the provided error ID"
                ))
                .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
                .andExpect(jsonPath("$.errorId").isNotEmpty());
    }

    @Test
    void shouldListTicketsFromJwtTenant() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID requesterId = UUID.randomUUID();
        TicketResponse response = response(TicketStatus.OPEN, TicketPriority.HIGH, null, null);
        when(ticketService.findPage(eq(tenantId), eq(null), eq(null), eq(null), eq(null), eq("created-desc"), eq(PageRequest.of(0, 10))))
                .thenReturn(new PageImpl<>(List.of(response), PageRequest.of(0, 10), 1));

        mockMvc.perform(get("/api/v1/tickets")
                        .with(authenticatedJwt(tenantId, requesterId, "AGENT")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(response.id().toString()))
                .andExpect(jsonPath("$.totalElements").value(1));

        verify(ticketService).findPage(tenantId, null, null, null, null, "created-desc", PageRequest.of(0, 10));
    }

    @Test
    void shouldValidatePaginationAndFilters() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID teamId = UUID.randomUUID();
        var pageable = PageRequest.of(2, 5);
        when(ticketService.findPage(tenantId, TicketStatus.OPEN, TicketPriority.HIGH,
                teamId, "erro", "priority-desc", pageable))
                .thenReturn(new PageImpl<>(List.of(), pageable, 0));
        mockMvc.perform(get("/api/v1/tickets").with(authenticatedJwt(tenantId, userId, "AGENT"))
                        .param("page", "2").param("size", "5").param("status", "OPEN")
                        .param("priority", "HIGH").param("teamId", teamId.toString())
                        .param("search", "erro").param("sort", "priority-desc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isEmpty())
                .andExpect(jsonPath("$.number").value(2));
        verify(ticketService).findPage(tenantId, TicketStatus.OPEN, TicketPriority.HIGH,
                teamId, "erro", "priority-desc", pageable);
        for (String query : List.of("page=-1", "size=0", "size=101", "sort=invalid", "status=INVALID", "teamId=invalid")) {
            mockMvc.perform(get("/api/v1/tickets?" + query)
                            .with(authenticatedJwt(tenantId, userId, "AGENT")))
                    .andExpect(status().isBadRequest());
        }
    }

    @Test
    void shouldReturnSummaryForJwtTenant() throws Exception {
        UUID tenantId = UUID.randomUUID();
        when(ticketService.summarize(tenantId)).thenReturn(new TicketSummaryResponse(125, 80, 19));
        mockMvc.perform(get("/api/v1/tickets/summary")
                        .with(authenticatedJwt(tenantId, UUID.randomUUID(), "AGENT")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(125))
                .andExpect(jsonPath("$.active").value(80))
                .andExpect(jsonPath("$.urgent").value(19));
    }

    @Test
    void shouldFindTicketByIdInsideJwtTenant() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID requesterId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        TicketResponse response = response(TicketStatus.OPEN, TicketPriority.HIGH, null, null);
        when(ticketService.findTicketById(ticketId, tenantId)).thenReturn(response);

        mockMvc.perform(get("/api/v1/tickets/{ticketId}", ticketId)
                        .with(authenticatedJwt(tenantId, requesterId, "CUSTOMER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(response.id().toString()));

        verify(ticketService).findTicketById(ticketId, tenantId);
    }

    @Test
    void shouldUpdateTicketDetails() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID requesterId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        UpdateTicketRequest request = new UpdateTicketRequest(
                "Updated", "Updated description", TicketType.PROBLEM
        );
        TicketResponse response = response(TicketStatus.OPEN, TicketPriority.HIGH, null, null);
        when(ticketService.updateTicket(ticketId, tenantId, requesterId, request))
                .thenReturn(response);

        mockMvc.perform(put("/api/v1/tickets/{ticketId}", ticketId)
                        .with(authenticatedJwt(tenantId, requesterId, "AGENT"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk());

        verify(ticketService).updateTicket(ticketId, tenantId, requesterId, request);
    }

    @Test
    void shouldChangePriority() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID requesterId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        TicketPriorityRequest request = new TicketPriorityRequest(TicketPriority.CRITICAL);
        when(ticketService.changePriority(
                ticketId, tenantId, requesterId, TicketPriority.CRITICAL
        ))
                .thenReturn(response(TicketStatus.OPEN, TicketPriority.CRITICAL, null, null));

        mockMvc.perform(patch("/api/v1/tickets/{ticketId}/priority", ticketId)
                        .with(authenticatedJwt(tenantId, requesterId, "AGENT"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.priority").value("CRITICAL"));

        verify(ticketService).changePriority(
                ticketId, tenantId, requesterId, TicketPriority.CRITICAL
        );
    }

    @Test
    void shouldChangeStatus() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID requesterId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        TicketStatusRequest request = new TicketStatusRequest(TicketStatus.IN_PROGRESS);
        when(ticketService.changeStatus(
                ticketId, tenantId, requesterId, TicketStatus.IN_PROGRESS
        ))
                .thenReturn(response(TicketStatus.IN_PROGRESS, TicketPriority.HIGH, null, null));

        mockMvc.perform(patch("/api/v1/tickets/{ticketId}/status", ticketId)
                        .with(authenticatedJwt(tenantId, requesterId, "AGENT"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("IN_PROGRESS"));

        verify(ticketService).changeStatus(
                ticketId, tenantId, requesterId, TicketStatus.IN_PROGRESS
        );
    }

    @Test
    void shouldResolveTicketWithDescription() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID requesterId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        String resolutionDescription = " Restarted the payment worker ";
        ResolveTicketRequest request = new ResolveTicketRequest(resolutionDescription);
        TicketResponse response = response(
                TicketStatus.RESOLVED,
                TicketPriority.HIGH,
                null,
                null
        );
        when(ticketService.resolveTicket(
                ticketId, tenantId, requesterId, resolutionDescription
        )).thenReturn(response);

        mockMvc.perform(post("/api/v1/tickets/{ticketId}/resolve", ticketId)
                        .with(authenticatedJwt(tenantId, requesterId, "AGENT"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RESOLVED"))
                .andExpect(jsonPath("$.resolutionDescription")
                        .value("Restarted the payment worker"));

        verify(ticketService).resolveTicket(
                ticketId, tenantId, requesterId, resolutionDescription
        );
    }

    @Test
    void shouldRejectBlankResolutionDescription() throws Exception {
        mockMvc.perform(post(
                        "/api/v1/tickets/{ticketId}/resolve",
                        UUID.randomUUID()
                )
                        .with(authenticatedJwt(
                                UUID.randomUUID(),
                                UUID.randomUUID(),
                                "AGENT"
                        ))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "resolutionDescription": " "
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[0].field")
                        .value("resolutionDescription"));

        verifyNoInteractions(ticketService);
    }

    @Test
    void shouldRequireAuthenticationToResolveTicket() throws Exception {
        mockMvc.perform(post(
                        "/api/v1/tickets/{ticketId}/resolve",
                        UUID.randomUUID()
                )
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new ResolveTicketRequest("Applied the fix")
                        )))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(ticketService);
    }

    @Test
    void shouldReturnConflictWhenTicketCannotBeResolved() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID requesterId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        String resolutionDescription = "Applied the permanent fix";
        when(ticketService.resolveTicket(
                ticketId,
                tenantId,
                requesterId,
                resolutionDescription
        )).thenThrow(new InvalidTicketStateException(
                "Ticket cannot be resolved from its current status"
        ));

        mockMvc.perform(post("/api/v1/tickets/{ticketId}/resolve", ticketId)
                        .with(authenticatedJwt(tenantId, requesterId, "AGENT"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new ResolveTicketRequest(resolutionDescription)
                        )))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.title").value("Invalid ticket state"))
                .andExpect(jsonPath("$.detail").value(
                        "Ticket cannot be resolved from its current status"
                ))
                .andExpect(jsonPath("$.code").value("INVALID_TICKET_STATE"));
    }

    @Test
    void shouldAssignUser() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID requesterId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        UUID assigneeId = UUID.randomUUID();
        TicketAssigneeRequest request = new TicketAssigneeRequest(assigneeId);
        when(ticketService.assignUser(ticketId, tenantId, requesterId, assigneeId))
                .thenReturn(response(TicketStatus.OPEN, TicketPriority.HIGH, assigneeId, null));

        mockMvc.perform(patch("/api/v1/tickets/{ticketId}/assignee", ticketId)
                        .with(authenticatedJwt(tenantId, requesterId, "MANAGER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.assignedUserId").value(assigneeId.toString()));

        verify(ticketService).assignUser(ticketId, tenantId, requesterId, assigneeId);
    }

    @Test
    void shouldAssignTeam() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID requesterId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        UUID teamId = UUID.randomUUID();
        TicketTeamRequest request = new TicketTeamRequest(teamId);
        when(ticketService.assignTeam(ticketId, tenantId, requesterId, teamId))
                .thenReturn(response(TicketStatus.OPEN, TicketPriority.HIGH, null, teamId));

        mockMvc.perform(patch("/api/v1/tickets/{ticketId}/team", ticketId)
                        .with(authenticatedJwt(tenantId, requesterId, "MANAGER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.teamId").value(teamId.toString()));

        verify(ticketService).assignTeam(ticketId, tenantId, requesterId, teamId);
    }

    @Test
    void shouldListTicketHistoryInsideJwtTenant() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID requesterId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        UUID historyId = UUID.randomUUID();
        Instant createdAt = Instant.now();
        TicketHistoryResponse response = new TicketHistoryResponse(
                historyId,
                "STATUS_CHANGED",
                "status",
                "OPEN",
                "IN_PROGRESS",
                requesterId,
                "Agent",
                createdAt
        );
        when(ticketHistoryService.findAllByTicket(ticketId, tenantId))
                .thenReturn(List.of(response));

        mockMvc.perform(get("/api/v1/tickets/{ticketId}/history", ticketId)
                        .with(authenticatedJwt(tenantId, requesterId, "AGENT")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(historyId.toString()))
                .andExpect(jsonPath("$[0].action").value("STATUS_CHANGED"))
                .andExpect(jsonPath("$[0].fieldName").value("status"))
                .andExpect(jsonPath("$[0].oldValue").value("OPEN"))
                .andExpect(jsonPath("$[0].newValue").value("IN_PROGRESS"))
                .andExpect(jsonPath("$[0].userId").value(requesterId.toString()))
                .andExpect(jsonPath("$[0].userName").value("Agent"))
                .andExpect(jsonPath("$[0].createdAt").value(createdAt.toString()));

        verify(ticketHistoryService).findAllByTicket(ticketId, tenantId);
    }

    @Test
    void shouldCreateTicketCommentUsingTenantAndAuthorFromJwt() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID authorId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        UUID commentId = UUID.randomUUID();
        Instant now = Instant.now();
        TicketCommentRequest request = new TicketCommentRequest(
                "We identified the cause.",
                false
        );
        TicketCommentResponse response = new TicketCommentResponse(
                commentId,
                authorId,
                "Support Agent",
                request.content(),
                request.internal(),
                now,
                now
        );
        when(ticketCommentService.create(ticketId, tenantId, authorId, request))
                .thenReturn(response);

        mockMvc.perform(post("/api/v1/tickets/{ticketId}/comments", ticketId)
                        .with(authenticatedJwt(tenantId, authorId, "AGENT"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(commentId.toString()))
                .andExpect(jsonPath("$.authorId").value(authorId.toString()))
                .andExpect(jsonPath("$.authorName").value("Support Agent"))
                .andExpect(jsonPath("$.content").value(request.content()))
                .andExpect(jsonPath("$.internal").value(false));

        verify(ticketCommentService).create(ticketId, tenantId, authorId, request);
    }

    @Test
    void shouldRejectBlankTicketComment() throws Exception {
        mockMvc.perform(post(
                        "/api/v1/tickets/{ticketId}/comments",
                        UUID.randomUUID()
                )
                        .with(authenticatedJwt(
                                UUID.randomUUID(),
                                UUID.randomUUID(),
                                "AGENT"
                        ))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "content": " ",
                                  "internal": false
                                }
                                """))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(ticketCommentService);
    }

    @Test
    void shouldAllowCustomerToCreatePublicComment() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        TicketCommentRequest request = new TicketCommentRequest("Public update", false);
        Instant now = Instant.now();
        when(ticketCommentService.create(ticketId, tenantId, customerId, request))
                .thenReturn(new TicketCommentResponse(
                        UUID.randomUUID(), customerId, "Customer", request.content(), false, now, now));

        mockMvc.perform(post("/api/v1/tickets/{ticketId}/comments", ticketId)
                        .with(authenticatedJwt(tenantId, customerId, "CUSTOMER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.internal").value(false));

        verify(ticketCommentService).create(ticketId, tenantId, customerId, request);
    }

    @Test
    void shouldAllowInternalRoleToCreateInternalComment() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID managerId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        TicketCommentRequest request = new TicketCommentRequest("Internal note", true);
        Instant now = Instant.now();
        when(ticketCommentService.create(ticketId, tenantId, managerId, request))
                .thenReturn(new TicketCommentResponse(
                        UUID.randomUUID(), managerId, "Manager", request.content(), true, now, now));

        mockMvc.perform(post("/api/v1/tickets/{ticketId}/comments", ticketId)
                        .with(authenticatedJwt(tenantId, managerId, "MANAGER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.internal").value(true));

        verify(ticketCommentService).create(ticketId, tenantId, managerId, request);
    }

    @Test
    void shouldListTicketCommentsInsideJwtTenant() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID authorId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        UUID commentId = UUID.randomUUID();
        Instant now = Instant.now();
        TicketCommentResponse response = new TicketCommentResponse(
                commentId,
                authorId,
                "Support Agent",
                "We identified the cause.",
                false,
                now,
                now
        );
        when(ticketCommentService.findAllByTicket(ticketId, tenantId, false))
                .thenReturn(List.of(response));

        mockMvc.perform(get("/api/v1/tickets/{ticketId}/comments", ticketId)
                        .with(authenticatedJwt(tenantId, authorId, "CUSTOMER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(commentId.toString()))
                .andExpect(jsonPath("$[0].authorId").value(authorId.toString()))
                .andExpect(jsonPath("$[0].content").value(response.content()))
                .andExpect(jsonPath("$[0].createdAt").value(now.toString()));

        verify(ticketCommentService).findAllByTicket(ticketId, tenantId, false);
    }

    @Test
    void shouldAllowInternalRolesToListInternalTicketComments() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID agentId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();

        mockMvc.perform(get("/api/v1/tickets/{ticketId}/comments", ticketId)
                        .with(authenticatedJwt(tenantId, agentId, "AGENT")))
                .andExpect(status().isOk());

        verify(ticketCommentService).findAllByTicket(ticketId, tenantId, true);
    }

    @Test
    void shouldForbidCustomerFromCreatingInternalComment() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();

        mockMvc.perform(post("/api/v1/tickets/{ticketId}/comments", UUID.randomUUID())
                        .with(authenticatedJwt(tenantId, customerId, "CUSTOMER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "content": "Private note",
                                  "internal": true
                                }
                                """))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));

        verifyNoInteractions(ticketCommentService);
    }

    @Test
    void shouldScopeTicketSlaAlertsForAgent() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID agentId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();

        mockMvc.perform(get("/api/v1/tickets/{ticketId}/sla-alerts", ticketId)
                        .with(authenticatedJwt(tenantId, agentId, "AGENT")))
                .andExpect(status().isOk());

        verify(ticketSlaAlertService).findByTicket(
                eq(ticketId), eq(tenantId), eq(agentId), eq(false), any());
    }

    @Test
    void shouldForbidCustomerFromTicketSlaAlerts() throws Exception {
        mockMvc.perform(get("/api/v1/tickets/{ticketId}/sla-alerts", UUID.randomUUID())
                        .with(authenticatedJwt(
                                UUID.randomUUID(), UUID.randomUUID(), "CUSTOMER")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));

        verifyNoInteractions(ticketSlaAlertService);
    }

    private RequestPostProcessor authenticatedJwt(
            UUID tenantId,
            UUID requesterId,
            String role
    ) {
        return jwt()
                .jwt(token -> token
                        .subject(requesterId.toString())
                        .claim("tenantId", tenantId.toString()))
                .authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }

    private CreateTicketRequest request(UUID managedServiceId, UUID teamId) {
        return new CreateTicketRequest(
                "Error processing payment",
                "Payment returns error 500",
                TicketType.INCIDENT,
                TicketPriority.HIGH,
                managedServiceId,
                teamId
        );
    }

    private TicketResponse response(
            TicketStatus status,
            TicketPriority priority,
            UUID assignedUserId,
            UUID teamId
    ) {
        Instant now = Instant.now();
        return new TicketResponse(
                UUID.randomUUID(),
                "Ticket",
                "Description",
                TicketType.INCIDENT,
                priority,
                status,
                UUID.randomUUID(),
                UUID.randomUUID(),
                assignedUserId,
                teamId,
                UUID.randomUUID(),
                now.plusSeconds(1800),
                now.plusSeconds(900),
                null,
                now.plusSeconds(14400),
                now.plusSeconds(7200),
                status == TicketStatus.RESOLVED ? now : null,
                status == TicketStatus.RESOLVED || status == TicketStatus.CLOSED
                        ? "Restarted the payment worker"
                        : null,
                status == TicketStatus.CLOSED ? now : null,
                now,
                now
        );
    }
}
