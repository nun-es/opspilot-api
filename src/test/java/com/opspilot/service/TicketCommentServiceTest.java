package com.opspilot.service;

import com.opspilot.dto.request.TicketCommentRequest;
import com.opspilot.dto.response.TicketCommentResponse;
import com.opspilot.exception.TicketNotFoundException;
import com.opspilot.exception.UserNotFoundException;
import com.opspilot.mapper.TicketCommentMapper;
import com.opspilot.model.Tenant;
import com.opspilot.model.Ticket;
import com.opspilot.model.TicketComment;
import com.opspilot.model.User;
import com.opspilot.repository.TicketCommentRepository;
import com.opspilot.repository.TicketRepository;
import com.opspilot.repository.UserRepository;
import com.opspilot.security.ticket.TicketAuthorizationPolicy;
import com.opspilot.security.ticket.TicketOperation;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TicketCommentServiceTest {

    @Mock
    private TicketCommentRepository ticketCommentRepository;
    @Mock
    private TicketRepository ticketRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private TicketCommentMapper ticketCommentMapper;
    @Mock
    private TicketAuthorizationPolicy ticketAuthorizationPolicy;

    private TicketCommentService ticketCommentService;

    @BeforeEach
    void setUp() {
        ticketCommentService = new TicketCommentService(
                ticketCommentRepository,
                ticketRepository,
                userRepository,
                ticketCommentMapper,
                ticketAuthorizationPolicy
        );
    }

    @Test
    void shouldCreatePublicCommentAndMarkFirstResponseFromSupport() {
        UUID tenantId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        UUID requesterId = UUID.randomUUID();
        UUID authorId = UUID.randomUUID();
        Tenant tenant = mock(Tenant.class);
        Ticket ticket = mock(Ticket.class);
        User requester = mock(User.class);
        User author = mock(User.class);
        TicketCommentRequest request = new TicketCommentRequest("Public reply", false);
        TicketCommentResponse expected = response(authorId, request);
        when(tenant.getId()).thenReturn(tenantId);
        when(ticketRepository.findByIdAndTenantId(ticketId, tenantId))
                .thenReturn(Optional.of(ticket));
        when(userRepository.findByIdAndTenantId(authorId, tenantId))
                .thenReturn(Optional.of(author));
        when(ticket.getTenant()).thenReturn(tenant);
        when(author.getTenant()).thenReturn(tenant);
        when(ticket.getId()).thenReturn(ticketId);
        when(author.getId()).thenReturn(authorId);
        when(ticket.getRequester()).thenReturn(requester);
        when(requester.getId()).thenReturn(requesterId);
        when(ticketCommentRepository.save(org.mockito.ArgumentMatchers.any(TicketComment.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(ticketCommentMapper.toResponse(org.mockito.ArgumentMatchers.any(TicketComment.class)))
                .thenReturn(expected);

        TicketCommentResponse actual = ticketCommentService.create(
                ticketId,
                tenantId,
                authorId,
                request
        );

        assertSame(expected, actual);
        ArgumentCaptor<TicketComment> captor = ArgumentCaptor.forClass(TicketComment.class);
        verify(ticketCommentRepository).save(captor.capture());
        TicketComment comment = captor.getValue();
        assertSame(ticket, comment.getTicket());
        assertSame(author, comment.getAuthor());
        assertEquals("Public reply", comment.getContent());
        verify(ticketAuthorizationPolicy).assertCanModify(
                ticket, tenantId, authorId, TicketOperation.UPDATE_DETAILS);
        verify(ticket).markFirstResponse();
    }

    @Test
    void shouldNotMarkInternalCommentAsFirstResponse() {
        UUID tenantId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        UUID authorId = UUID.randomUUID();
        Tenant tenant = mock(Tenant.class);
        Ticket ticket = mock(Ticket.class);
        User author = mock(User.class);
        TicketCommentRequest request = new TicketCommentRequest("Internal note", true);
        when(tenant.getId()).thenReturn(tenantId);
        when(ticketRepository.findByIdAndTenantId(ticketId, tenantId))
                .thenReturn(Optional.of(ticket));
        when(userRepository.findByIdAndTenantId(authorId, tenantId))
                .thenReturn(Optional.of(author));
        when(ticket.getTenant()).thenReturn(tenant);
        when(author.getTenant()).thenReturn(tenant);
        when(ticket.getId()).thenReturn(ticketId);
        when(author.getId()).thenReturn(authorId);
        when(ticketCommentRepository.save(org.mockito.ArgumentMatchers.any(TicketComment.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        ticketCommentService.create(ticketId, tenantId, authorId, request);

        verify(ticket, never()).markFirstResponse();
    }

    @Test
    void shouldListInternalCommentsOnlyAfterValidatingTicketTenant() {
        UUID tenantId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        Ticket ticket = mock(Ticket.class);
        List<TicketComment> comments = List.of(mock(TicketComment.class));
        List<TicketCommentResponse> expected = List.of(response(
                UUID.randomUUID(),
                new TicketCommentRequest("Comment", false)
        ));
        when(ticketRepository.findByIdAndTenantId(ticketId, tenantId))
                .thenReturn(Optional.of(ticket));
        when(ticketCommentRepository
                .findAllByTicketIdAndTenant_IdOrderByCreatedAtAsc(ticketId, tenantId))
                .thenReturn(comments);
        when(ticketCommentMapper.toResponseList(comments)).thenReturn(expected);

        List<TicketCommentResponse> actual = ticketCommentService.findAllByTicket(
                ticketId,
                tenantId,
                true
        );

        assertSame(expected, actual);
        verify(ticketAuthorizationPolicy).assertCanView(ticket, tenantId);
        verify(ticketCommentRepository)
                .findAllByTicketIdAndTenant_IdOrderByCreatedAtAsc(ticketId, tenantId);
    }

    @Test
    void shouldListOnlyPublicCommentsWhenInternalAccessIsDisabled() {
        UUID tenantId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        List<TicketComment> comments = List.of(mock(TicketComment.class));
        List<TicketCommentResponse> expected = List.of(response(
                UUID.randomUUID(),
                new TicketCommentRequest("Public comment", false)
        ));
        when(ticketRepository.findByIdAndTenantId(ticketId, tenantId))
                .thenReturn(Optional.of(mock(Ticket.class)));
        when(ticketCommentRepository
                .findAllByTicketIdAndTenant_IdAndInternalFalseOrderByCreatedAtAsc(
                        ticketId, tenantId))
                .thenReturn(comments);
        when(ticketCommentMapper.toResponseList(comments)).thenReturn(expected);

        List<TicketCommentResponse> actual = ticketCommentService.findAllByTicket(
                ticketId,
                tenantId,
                false
        );

        assertSame(expected, actual);
        verify(ticketCommentRepository)
                .findAllByTicketIdAndTenant_IdAndInternalFalseOrderByCreatedAtAsc(
                        ticketId, tenantId);
        verify(ticketCommentRepository, never())
                .findAllByTicketIdAndTenant_IdOrderByCreatedAtAsc(ticketId, tenantId);
    }

    @Test
    void shouldHideCommentsWhenTicketIsOutsideRequestedTenant() {
        UUID tenantId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        when(ticketRepository.findByIdAndTenantId(ticketId, tenantId))
                .thenReturn(Optional.empty());

        assertThrows(
                TicketNotFoundException.class,
                () -> ticketCommentService.findAllByTicket(ticketId, tenantId, false)
        );

        verifyNoInteractions(ticketCommentRepository, ticketCommentMapper);
    }

    @Test
    void shouldRejectUnknownAuthorInsideTenant() {
        UUID tenantId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        UUID authorId = UUID.randomUUID();
        when(ticketRepository.findByIdAndTenantId(ticketId, tenantId))
                .thenReturn(Optional.of(mock(Ticket.class)));
        when(userRepository.findByIdAndTenantId(authorId, tenantId))
                .thenReturn(Optional.empty());

        assertThrows(
                UserNotFoundException.class,
                () -> ticketCommentService.create(
                        ticketId,
                        tenantId,
                        authorId,
                        new TicketCommentRequest("Comment", false)
                )
        );

        verifyNoInteractions(ticketCommentRepository, ticketCommentMapper);
    }

    private TicketCommentResponse response(
            UUID authorId,
            TicketCommentRequest request
    ) {
        Instant now = Instant.now();
        return new TicketCommentResponse(
                UUID.randomUUID(),
                authorId,
                "Author",
                request.content(),
                request.internal(),
                now,
                now
        );
    }
}
