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
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.beans.factory.annotation.Autowired;
import com.opspilot.enums.NotificationEventType;
import com.opspilot.messaging.event.NotificationRequestedEvent;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
public class TicketCommentService {

    private final TicketCommentRepository ticketCommentRepository;
    private final TicketRepository ticketRepository;
    private final UserRepository userRepository;
    private final TicketCommentMapper ticketCommentMapper;
    private final ApplicationEventPublisher eventPublisher;

    @Autowired
    public TicketCommentService(
            TicketCommentRepository ticketCommentRepository,
            TicketRepository ticketRepository,
            UserRepository userRepository,
            TicketCommentMapper ticketCommentMapper,
            ApplicationEventPublisher eventPublisher
    ) {
        this.ticketCommentRepository = ticketCommentRepository;
        this.ticketRepository = ticketRepository;
        this.userRepository = userRepository;
        this.ticketCommentMapper = ticketCommentMapper;
        this.eventPublisher = eventPublisher;
    }

    public TicketCommentService(TicketCommentRepository comments,TicketRepository tickets,UserRepository users,TicketCommentMapper mapper){this(comments,tickets,users,mapper,null);}

    @Transactional
    @PreAuthorize("!#request.internal() or hasAnyRole('ADMIN', 'MANAGER', 'AGENT')")
    public TicketCommentResponse create(
            UUID ticketId,
            UUID tenantId,
            UUID authorId,
            TicketCommentRequest request
    ) {
        Ticket ticket = findTicketByIdAndTenant(ticketId, tenantId);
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

        if (!request.internal() && eventPublisher != null) {
            java.util.LinkedHashSet<UUID> recipients = new java.util.LinkedHashSet<>();
            recipients.add(ticket.getRequester().getId());
            if (ticket.getAssignedUser() != null) recipients.add(ticket.getAssignedUser().getId());
            recipients.remove(authorId);
            eventPublisher.publishEvent(NotificationRequestedEvent.ticket(tenantId, NotificationEventType.PUBLIC_COMMENT,
                    ticketId, "Novo comentário", "Há um novo comentário público no ticket '" + ticket.getTitle() + "'.", List.copyOf(recipients)));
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
        findTicketByIdAndTenant(ticketId, tenantId);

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
