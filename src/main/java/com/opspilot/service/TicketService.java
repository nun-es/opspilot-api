package com.opspilot.service;

import com.opspilot.dto.request.CreateTicketRequest;
import com.opspilot.dto.request.UpdateTicketRequest;
import com.opspilot.dto.response.TicketResponse;
import com.opspilot.enums.TicketPriority;
import com.opspilot.enums.TicketStatus;
import com.opspilot.exception.ManagedServiceNotFoundException;
import com.opspilot.exception.SlaPolicyNotFoundException;
import com.opspilot.exception.TeamNotFoundException;
import com.opspilot.exception.TicketNotFoundException;
import com.opspilot.exception.UserNotFoundException;
import com.opspilot.mapper.TicketMapper;
import com.opspilot.model.ManagedService;
import com.opspilot.model.SlaPolicy;
import com.opspilot.model.Team;
import com.opspilot.model.Ticket;
import com.opspilot.model.User;
import com.opspilot.repository.ManagedServiceRepository;
import com.opspilot.repository.SlaPolicyRepository;
import com.opspilot.repository.TeamRepository;
import com.opspilot.repository.TicketRepository;
import com.opspilot.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
public class TicketService {

    private final TicketRepository ticketRepository;
    private final UserRepository userRepository;
    private final ManagedServiceRepository managedServiceRepository;
    private final TeamRepository teamRepository;
    private final SlaPolicyRepository slaPolicyRepository;
    private final TicketMapper ticketMapper;

    public TicketService(
            TicketRepository ticketRepository,
            UserRepository userRepository,
            ManagedServiceRepository managedServiceRepository,
            TeamRepository teamRepository,
            SlaPolicyRepository slaPolicyRepository,
            TicketMapper ticketMapper
    ) {
        this.ticketRepository = ticketRepository;
        this.userRepository = userRepository;
        this.managedServiceRepository = managedServiceRepository;
        this.teamRepository = teamRepository;
        this.slaPolicyRepository = slaPolicyRepository;
        this.ticketMapper = ticketMapper;
    }

    @Transactional
    public TicketResponse create(
            CreateTicketRequest request,
            UUID tenantId,
            UUID requesterId
    ) {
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

        return ticketMapper.toResponse(ticketRepository.save(ticket));
    }

    @Transactional(readOnly = true)
    public List<TicketResponse> findAllByTenant(UUID tenantId) {
        return ticketMapper.toResponseList(
                ticketRepository.findAllByTenantId(tenantId)
        );
    }

    @Transactional(readOnly = true)
    public TicketResponse findTicketById(UUID ticketId, UUID tenantId) {
        return ticketMapper.toResponse(findByIdAndTenant(ticketId, tenantId));
    }

    @Transactional
    public TicketResponse updateTicket(
            UUID ticketId,
            UUID tenantId,
            UpdateTicketRequest request
    ) {
        Ticket ticket = findByIdAndTenant(ticketId, tenantId);
        ticket.updateDetails(request.title(), request.description(), request.type());

        return ticketMapper.toResponse(ticket);
    }

    @Transactional
    public TicketResponse changePriority(
            UUID ticketId,
            UUID tenantId,
            TicketPriority priority
    ) {
        Ticket ticket = findByIdAndTenant(ticketId, tenantId);
        SlaPolicy slaPolicy = findActiveSla(
                tenantId,
                ticket.getService().getId(),
                priority
        );

        ticket.changePriority(priority);
        ticket.applySla(slaPolicy);

        return ticketMapper.toResponse(ticket);
    }

    @Transactional
    public TicketResponse changeStatus(
            UUID ticketId,
            UUID tenantId,
            TicketStatus status
    ) {
        Ticket ticket = findByIdAndTenant(ticketId, tenantId);

        switch (status) {
            case OPEN -> ticket.reopen();
            case ASSIGNED -> ticket.markAssigned();
            case IN_PROGRESS -> ticket.startProgress();
            case WAITING_FOR_CUSTOMER -> ticket.waitForCustomer();
            case RESOLVED -> ticket.resolve();
            case CLOSED -> ticket.close();
            case CANCELLED -> ticket.cancel();
        }

        return ticketMapper.toResponse(ticket);
    }

    @Transactional
    public TicketResponse assignUser(
            UUID ticketId,
            UUID tenantId,
            UUID userId
    ) {
        Ticket ticket = findByIdAndTenant(ticketId, tenantId);
        User user = userRepository.findByIdAndTenantId(userId, tenantId)
                .orElseThrow(UserNotFoundException::new);

        ticket.assignTo(user);

        return ticketMapper.toResponse(ticket);
    }

    @Transactional
    public TicketResponse assignTeam(
            UUID ticketId,
            UUID tenantId,
            UUID teamId
    ) {
        Ticket ticket = findByIdAndTenant(ticketId, tenantId);
        Team team = teamRepository.findByIdAndTenantId(teamId, tenantId)
                .orElseThrow(TeamNotFoundException::new);

        ticket.assignTo(team);

        return ticketMapper.toResponse(ticket);
    }

    private Ticket findByIdAndTenant(UUID ticketId, UUID tenantId) {
        return ticketRepository.findByIdAndTenantId(ticketId, tenantId)
                .orElseThrow(TicketNotFoundException::new);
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
}
