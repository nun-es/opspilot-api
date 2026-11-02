package com.opspilot.service;

import com.opspilot.dto.request.CreateTicketRequest;
import com.opspilot.dto.request.UpdateTicketRequest;
import com.opspilot.dto.response.TicketResponse;
import com.opspilot.dto.response.TicketSummaryResponse;
import com.opspilot.enums.TicketPriority;
import com.opspilot.enums.TicketStatus;
import com.opspilot.enums.TicketType;
import com.opspilot.exception.*;
import com.opspilot.mapper.TicketMapper;
import com.opspilot.messaging.event.TicketCreatedEvent;
import com.opspilot.messaging.event.TicketCorrelationRequestedEvent;
import com.opspilot.messaging.event.TicketResolvedEvent;
import com.opspilot.model.*;
import com.opspilot.repository.*;
import com.opspilot.security.ticket.TicketAccess;
import com.opspilot.security.ticket.TicketAccessScope;
import com.opspilot.security.ticket.TicketAuthorizationPolicy;
import com.opspilot.security.ticket.TicketOperation;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class TicketService {

    private final TicketRepository ticketRepository;
    private final UserRepository userRepository;
    private final ManagedServiceRepository managedServiceRepository;
    private final TeamRepository teamRepository;
    private final SlaPolicyRepository slaPolicyRepository;
    private final TicketMapper ticketMapper;
    private final TicketHistoryService ticketHistoryService;
    private final ApplicationEventPublisher applicationEventPublisher;
    private final TicketAuthorizationPolicy ticketAuthorizationPolicy;

    public TicketService(
            TicketRepository ticketRepository,
            UserRepository userRepository,
            ManagedServiceRepository managedServiceRepository,
            TeamRepository teamRepository,
            SlaPolicyRepository slaPolicyRepository,
            TicketMapper ticketMapper,
            TicketHistoryService ticketHistoryService,
            ApplicationEventPublisher applicationEventPublisher,
            TicketAuthorizationPolicy ticketAuthorizationPolicy
    ) {
        this.ticketRepository = ticketRepository;
        this.userRepository = userRepository;
        this.managedServiceRepository = managedServiceRepository;
        this.teamRepository = teamRepository;
        this.slaPolicyRepository = slaPolicyRepository;
        this.ticketMapper = ticketMapper;
        this.ticketHistoryService = ticketHistoryService;
        this.applicationEventPublisher = applicationEventPublisher;
        this.ticketAuthorizationPolicy = ticketAuthorizationPolicy;
    }

    @Transactional
    public TicketResponse create(
            CreateTicketRequest request,
            UUID tenantId,
            UUID requesterId
    ) {
        ticketAuthorizationPolicy.assertCanCreate(tenantId, requesterId);
        User requester = userRepository.findByIdAndTenantId(requesterId, tenantId)
                .orElseThrow(UserNotFoundException::new);

        ManagedService managedService = managedServiceRepository.findByIdAndTenantId(
                request.managedServiceId(),
                tenantId
        ).orElseThrow(ManagedServiceNotFoundException::new);

        Team team = null;
        if (request.teamId() != null) {
            team = teamRepository.findByIdAndTenantId(request.teamId(), tenantId)
                    .orElseThrow(TeamNotFoundException::new);
        }

        SlaPolicy slaPolicy = findActiveSla(
                tenantId,
                request.managedServiceId(),
                request.priority()
        );

        Ticket ticket = new Ticket(
                requester,
                request.title(),
                request.description(),
                request.type(),
                request.priority()
        );
        ticket.relateTo(managedService);
        ticket.assignTo(team);
        ticket.applySla(slaPolicy);

        Ticket ticketCreated = ticketRepository.save(ticket);

        ticketHistoryService.record(
                ticketCreated,
                requester,
                "TICKET_CREATED",
                null,
                null,
                null
        );

        applicationEventPublisher.publishEvent(new TicketCreatedEvent(
                ticketCreated.getId(),
                tenantId
        ));
        requestCorrelation(ticketCreated, tenantId);

        return ticketMapper.toResponse(ticketCreated);
    }

    @Transactional(readOnly = true)
    public Page<TicketResponse> findPage(UUID tenantId, TicketStatus status, TicketPriority priority,
                                         UUID teamId, String search, String sort, Pageable pageable) {
        TicketAccess access = ticketAuthorizationPolicy.currentAccess(tenantId);
        String normalized = search == null ? "" : search.trim().toLowerCase(java.util.Locale.ROOT);
        String identifier = normalized.replaceFirst("^#", "").replace("-", "");
        Page<UUID> ids = access.scope() == TicketAccessScope.ORGANIZATION
                ? ticketRepository.findPageIds(tenantId,
                status == null ? null : status.name(), priority == null ? null : priority.name(),
                teamId, normalized, identifier, sort, pageable)
                : ticketRepository.findAccessiblePageIds(
                tenantId, access.userId(), access.scope().name(),
                status == null ? null : status.name(), priority == null ? null : priority.name(),
                teamId, normalized, identifier, sort, pageable);
        if (ids.isEmpty()) {
            return new PageImpl<>(List.of(), pageable, ids.getTotalElements());
        }
        Map<UUID, Ticket> byId = ticketRepository.findByTenantIdAndIdIn(tenantId, ids.getContent())
                .stream().collect(Collectors.toMap(Ticket::getId, Function.identity()));
        List<TicketResponse> content = ids.getContent().stream()
                .map(byId::get).map(ticketMapper::toResponse).toList();
        return new PageImpl<>(content, pageable, ids.getTotalElements());
    }

    @Transactional(readOnly = true)
    public TicketSummaryResponse summarize(UUID tenantId) {
        TicketAccess access = ticketAuthorizationPolicy.currentAccess(tenantId);
        var summary = access.scope() == TicketAccessScope.ORGANIZATION
                ? ticketRepository.summarize(tenantId)
                : ticketRepository.summarizeAccessible(
                tenantId, access.userId(), access.scope().name());
        return new TicketSummaryResponse(summary.getTotal(), summary.getActive(), summary.getUrgent());
    }

    @Transactional(readOnly = true)
    public TicketResponse findTicketById(UUID ticketId, UUID tenantId) {
        Ticket ticket = findByIdAndTenant(ticketId, tenantId);
        ticketAuthorizationPolicy.assertCanView(ticket, tenantId);
        return ticketMapper.toResponse(ticket);
    }

    @Transactional
    public TicketResponse updateTicket(
            UUID ticketId,
            UUID tenantId,
            UUID userId,
            UpdateTicketRequest request
    ) {
        Ticket ticket = findByIdAndTenant(ticketId, tenantId);
        ticketAuthorizationPolicy.assertCanModify(
                ticket, tenantId, userId, TicketOperation.UPDATE_DETAILS);
        User actor = findUserByIdAndTenant(userId, tenantId);

        String oldTitle = ticket.getTitle();
        String oldDescription = ticket.getDescription();
        TicketType oldType = ticket.getType();

        ticket.updateDetails(
                request.title(),
                request.description(),
                request.type()
        );

        if (!oldTitle.equals(request.title())) {
            ticketHistoryService.record(
                    ticket,
                    actor,
                    "TITLE_CHANGED",
                    "title",
                    oldTitle,
                    request.title()
            );
        }

        if (!oldDescription.equals(request.description())) {
            ticketHistoryService.record(
                    ticket,
                    actor,
                    "DESCRIPTION_CHANGED",
                    "description",
                    oldDescription,
                    request.description()
            );
        }

        if (oldType != request.type()) {
            ticketHistoryService.record(
                    ticket,
                    actor,
                    "TYPE_CHANGED",
                    "type",
                    oldType.name(),
                    request.type().name()
            );
        }

        requestCorrelation(ticket, tenantId);

        return ticketMapper.toResponse(ticket);
    }

    @Transactional
    public TicketResponse changePriority(
            UUID ticketId,
            UUID tenantId,
            UUID userId,
            TicketPriority priority
    ) {
        Ticket ticket = findByIdAndTenant(ticketId, tenantId);
        ticketAuthorizationPolicy.assertCanModify(
                ticket, tenantId, userId, TicketOperation.MANAGE_WORKFLOW);
        ticket.assertEditable();

        TicketPriority oldPriority = ticket.getPriority();

        if (oldPriority == priority) {
            return ticketMapper.toResponse(ticket);
        }

        User user = findUserByIdAndTenant(userId, tenantId);

        SlaPolicy slaPolicy = findActiveSla(
                tenantId,
                ticket.getService().getId(),
                priority
        );

        ticket.changePriority(priority);
        ticket.applySla(slaPolicy);

        ticketHistoryService.record(ticket, user, "PRIORITY_CHANGED", "priority", oldPriority.name(), priority.name());

        return ticketMapper.toResponse(ticket);
    }

    @Transactional
    public TicketResponse changeStatus(
            UUID ticketId,
            UUID tenantId,
            UUID userId,
            TicketStatus status
    ) {
        if (status == TicketStatus.RESOLVED) {
            throw new InvalidTicketStateException(
                    "Use the ticket resolution endpoint to resolve a ticket"
            );
        }

        Ticket ticket = findByIdAndTenant(ticketId, tenantId);
        ticketAuthorizationPolicy.assertCanModify(
                ticket, tenantId, userId, TicketOperation.MANAGE_WORKFLOW);
        TicketStatus oldStatus = ticket.getStatus();

        if (oldStatus == status) {
            return ticketMapper.toResponse(ticket);
        }

        User user = findUserByIdAndTenant(userId, tenantId);

        switch (status) {
            case OPEN -> ticket.reopen();
            case ASSIGNED -> ticket.markAssigned();
            case IN_PROGRESS -> ticket.startProgress();
            case WAITING_FOR_CUSTOMER -> ticket.waitForCustomer();
            case RESOLVED -> throw new InvalidTicketStateException(
                    "Ticket resolution requires a description"
            );
            case CLOSED -> ticket.close();
            case CANCELLED -> ticket.cancel();
        }

        ticketHistoryService.record(
                ticket,
                user,
                "STATUS_CHANGED",
                "status",
                oldStatus.name(),
                status.name()
        );

        requestCorrelation(ticket, tenantId);

        return ticketMapper.toResponse(ticket);
    }

    @Transactional
    public TicketResponse resolveTicket(
            UUID ticketId,
            UUID tenantId,
            UUID userId,
            String resolutionDescription
    ) {
        Ticket ticket = findByIdAndTenant(ticketId, tenantId);
        ticketAuthorizationPolicy.assertCanModify(
                ticket, tenantId, userId, TicketOperation.MANAGE_WORKFLOW);
        User actor = findUserByIdAndTenant(userId, tenantId);

        TicketStatus oldStatus = ticket.getStatus();

        if (oldStatus == TicketStatus.RESOLVED ||
                oldStatus == TicketStatus.CLOSED ||
                oldStatus == TicketStatus.CANCELLED) {
            throw new InvalidTicketStateException(
                    "Ticket cannot be resolved from its current status"
            );
        }

        ticket.resolve(resolutionDescription);

        ticketHistoryService.record(
                ticket,
                actor,
                "STATUS_CHANGED",
                "status",
                oldStatus.name(),
                TicketStatus.RESOLVED.name()
        );

        ticketHistoryService.record(
                ticket,
                actor,
                "TICKET_RESOLVED",
                "resolutionDescription",
                null,
                ticket.getResolutionDescription()
        );

        applicationEventPublisher.publishEvent(
                new TicketResolvedEvent(
                        ticket.getTenant().getId(),
                        ticketId
                )
        );
        requestCorrelation(ticket, tenantId);

        return ticketMapper.toResponse(ticket);
    }

    @Transactional
    public TicketResponse assignUser(
            UUID ticketId,
            UUID tenantId,
            UUID actorUserId,
            UUID assigneeUserId
    ) {
        Ticket ticket = findByIdAndTenant(ticketId, tenantId);
        ticketAuthorizationPolicy.assertCanModify(
                ticket, tenantId, actorUserId, TicketOperation.ASSIGN);
        ticket.assertEditable();
        User actor = findUserByIdAndTenant(actorUserId, tenantId);
        User assignee = findUserByIdAndTenant(assigneeUserId, tenantId);

        User oldAssignee = ticket.getAssignedUser();

        if (oldAssignee != null && oldAssignee.getId().equals(assigneeUserId)) {
            return ticketMapper.toResponse(ticket);
        }

        ticket.assignTo(assignee);

        ticketHistoryService.record(
                ticket,
                actor,
                "ASSIGNEE_CHANGED",
                "assignee",
                oldAssignee != null ? oldAssignee.getName() : null,
                assignee.getName()
        );

        return ticketMapper.toResponse(ticket);
    }

    @Transactional
    public TicketResponse assignTeam(
            UUID ticketId,
            UUID tenantId,
            UUID userId,
            UUID teamId
    ) {
        Ticket ticket = findByIdAndTenant(ticketId, tenantId);
        ticketAuthorizationPolicy.assertCanModify(
                ticket, tenantId, userId, TicketOperation.ASSIGN);
        ticket.assertEditable();

        User actor = findUserByIdAndTenant(userId, tenantId);

        Team team = teamRepository.findByIdAndTenantId(teamId, tenantId)
                .orElseThrow(TeamNotFoundException::new);

        Team oldTeam = ticket.getAssignedTeam();

        if (oldTeam != null && oldTeam.getId().equals(team.getId())) {
            return ticketMapper.toResponse(ticket);
        }

        ticket.assignTo(team);

        ticketHistoryService.record(
                ticket,
                actor,
                "TEAM_CHANGED",
                "team",
                oldTeam != null ? oldTeam.getName() : null,
                team.getName()
        );

        return ticketMapper.toResponse(ticket);
    }

    @Transactional
    public TicketResponse changeType(UUID ticketId, UUID tenantId, UUID userId, TicketType type) {
        Ticket ticket = findByIdAndTenant(ticketId, tenantId);
        ticketAuthorizationPolicy.assertCanModify(
                ticket, tenantId, userId, TicketOperation.MANAGE_WORKFLOW);
        ticket.assertEditable();

        TicketType oldType = ticket.getType();

        if (oldType == type) {
            return ticketMapper.toResponse(ticket);
        }

        User actor = findUserByIdAndTenant(userId, tenantId);

        ticket.changeType(type);

        ticketHistoryService.record(
                ticket,
                actor,
                "TYPE_CHANGED",
                "type",
                oldType.name(),
                type.name()
        );

        return ticketMapper.toResponse(ticket);
    }

    private Ticket findByIdAndTenant(UUID ticketId, UUID tenantId) {
        return ticketRepository.findByIdAndTenantId(ticketId, tenantId)
                .orElseThrow(TicketNotFoundException::new);
    }

    private User findUserByIdAndTenant(UUID userId, UUID tenantId) {
        return userRepository.findByIdAndTenantId(userId, tenantId).orElseThrow((UserNotFoundException::new));
    }

    private SlaPolicy findActiveSla(
            UUID tenantId,
            UUID managedServiceId,
            TicketPriority priority
    ) {
        return slaPolicyRepository
                .findByTenantIdAndManagedServiceIdAndPriorityAndActiveTrue(
                        tenantId,
                        managedServiceId,
                        priority
                )
                .orElseThrow(SlaPolicyNotFoundException::new);
    }

    private void requestCorrelation(Ticket ticket, UUID tenantId) {
        applicationEventPublisher.publishEvent(new TicketCorrelationRequestedEvent(
                ticket.getId(), tenantId));
    }
}
