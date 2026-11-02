package com.opspilot.service;

import com.opspilot.dto.request.TicketCommentRequest;
import com.opspilot.dto.response.TicketCommentResponse;
import com.opspilot.exception.TicketNotFoundException;
import com.opspilot.exception.UserNotFoundException;
import com.opspilot.mapper.TicketCommentMapper;
import com.opspilot.model.Ticket;
import com.opspilot.model.TicketComment;
import com.opspilot.model.User;
import com.opspilot.repository.TicketCommentRepository;
import com.opspilot.repository.TicketRepository;
import com.opspilot.repository.UserRepository;
import com.opspilot.security.ticket.TicketAuthorizationPolicy;
import com.opspilot.security.ticket.TicketOperation;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
public class TicketCommentService {

    private final TicketCommentRepository ticketCommentRepository;
    private final TicketRepository ticketRepository;
    private final UserRepository userRepository;
    private final TicketCommentMapper ticketCommentMapper;
    private final TicketAuthorizationPolicy ticketAuthorizationPolicy;

    public TicketCommentService(
            TicketCommentRepository ticketCommentRepository,
            TicketRepository ticketRepository,
            UserRepository userRepository,
            TicketCommentMapper ticketCommentMapper,
            TicketAuthorizationPolicy ticketAuthorizationPolicy
    ) {
        this.ticketCommentRepository = ticketCommentRepository;
        this.ticketRepository = ticketRepository;
        this.userRepository = userRepository;
        this.ticketCommentMapper = ticketCommentMapper;
        this.ticketAuthorizationPolicy = ticketAuthorizationPolicy;
    }

    @Transactional
    @PreAuthorize("!#request.internal() or hasAnyRole('ADMIN', 'MANAGER', 'AGENT')")
    public TicketCommentResponse create(
            UUID ticketId,
            UUID tenantId,
            UUID authorId,
            TicketCommentRequest request
    ) {
        Ticket ticket = findTicketByIdAndTenant(ticketId, tenantId);
        ticketAuthorizationPolicy.assertCanModify(
                ticket, tenantId, authorId, TicketOperation.UPDATE_DETAILS);
        User author = userRepository.findByIdAndTenantId(authorId, tenantId)
                .orElseThrow(UserNotFoundException::new);

        TicketComment comment = ticketCommentRepository.save(
                new TicketComment(
                        ticket,
                        author,
                        request.content(),
                        request.internal()
                )
        );

        if (!request.internal()
                && !ticket.getRequester().getId().equals(author.getId())) {
            ticket.markFirstResponse();
        }

        return ticketCommentMapper.toResponse(comment);
    }

    @Transactional(readOnly = true)
    @PreAuthorize("!#includeInternal or hasAnyRole('ADMIN', 'MANAGER', 'AGENT')")
    public List<TicketCommentResponse> findAllByTicket(
            UUID ticketId,
            UUID tenantId,
            boolean includeInternal
    ) {
        Ticket ticket = findTicketByIdAndTenant(ticketId, tenantId);
        ticketAuthorizationPolicy.assertCanView(ticket, tenantId);

        return ticketCommentMapper.toResponseList(
                includeInternal
                        ? ticketCommentRepository
                        .findAllByTicketIdAndTenant_IdOrderByCreatedAtAsc(
                                ticketId,
                                tenantId
                        )
                        : ticketCommentRepository
                        .findAllByTicketIdAndTenant_IdAndInternalFalseOrderByCreatedAtAsc(
                                ticketId,
                                tenantId
                        )
        );
    }

    private Ticket findTicketByIdAndTenant(UUID ticketId, UUID tenantId) {
        return ticketRepository.findByIdAndTenantId(ticketId, tenantId)
                .orElseThrow(TicketNotFoundException::new);
    }
}
