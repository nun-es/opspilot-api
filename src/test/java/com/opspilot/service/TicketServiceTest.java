package com.opspilot.service;

import com.opspilot.dto.request.CreateTicketRequest;
import com.opspilot.dto.request.UpdateTicketRequest;
import com.opspilot.dto.response.TicketResponse;
import com.opspilot.enums.TicketPriority;
import com.opspilot.enums.TicketStatus;
import com.opspilot.enums.TicketType;
import com.opspilot.enums.UserStatus;
import com.opspilot.exception.ManagedServiceNotFoundException;
import com.opspilot.exception.InvalidTicketStateException;
import com.opspilot.exception.SlaPolicyNotFoundException;
import com.opspilot.exception.TeamNotFoundException;
import com.opspilot.exception.TicketNotFoundException;
import com.opspilot.exception.UserNotFoundException;
import com.opspilot.mapper.TicketMapper;
import com.opspilot.messaging.event.TicketCreatedEvent;
import com.opspilot.model.ManagedService;
import com.opspilot.model.SlaPolicy;
import com.opspilot.model.Team;
import com.opspilot.model.Tenant;
import com.opspilot.model.Ticket;
import com.opspilot.model.User;
import com.opspilot.repository.ManagedServiceRepository;
import com.opspilot.repository.SlaPolicyRepository;
import com.opspilot.repository.TeamRepository;
import com.opspilot.repository.TicketRepository;
import com.opspilot.repository.UserRepository;
import com.opspilot.security.ticket.TicketAccess;
import com.opspilot.security.ticket.TicketAccessScope;
import com.opspilot.security.ticket.TicketAuthorizationPolicy;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TicketServiceTest {

    @Mock
    private TicketRepository ticketRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private ManagedServiceRepository managedServiceRepository;
    @Mock
    private TeamRepository teamRepository;
    @Mock
    private SlaPolicyRepository slaPolicyRepository;
    @Mock
    private TicketMapper ticketMapper;
    @Mock
    private TicketHistoryService ticketHistoryService;
    @Mock
    private ApplicationEventPublisher applicationEventPublisher;
    @Mock
    private TicketAuthorizationPolicy ticketAuthorizationPolicy;

    private TicketService ticketService;

    @BeforeEach
    void setUp() {
        ticketService = new TicketService(
                ticketRepository,
                userRepository,
                managedServiceRepository,
                teamRepository,
                slaPolicyRepository,
                ticketMapper,
                ticketHistoryService,
                applicationEventPublisher,
                ticketAuthorizationPolicy
        );
        lenient().when(ticketAuthorizationPolicy.currentAccess(any(UUID.class)))
                .thenAnswer(invocation -> new TicketAccess(
                        UUID.randomUUID(), TicketAccessScope.ORGANIZATION));
    }

    @Test
    void shouldCreateTicketInsideJwtTenantAndApplyActiveSla() {
        UUID tenantId = UUID.randomUUID();
        UUID requesterId = UUID.randomUUID();
        UUID serviceId = UUID.randomUUID();
        UUID teamId = UUID.randomUUID();
        Tenant tenant = tenant(tenantId);
        User requester = user(tenant, requesterId);
        ManagedService managedService = managedService(tenant, serviceId);
        Team team = team(tenant, teamId);
        SlaPolicy slaPolicy = new SlaPolicy(
                tenant,
                managedService,
                "High incidents",
                TicketPriority.HIGH,
                30,
                240
        );
        CreateTicketRequest request = request(serviceId, teamId);
        TicketResponse expected = new TicketResponse(
                UUID.randomUUID(),
                request.title(),
                request.description(),
                request.type(),
                request.priority(),
                TicketStatus.OPEN,
                serviceId,
                requesterId,
                null,
                teamId,
                UUID.randomUUID(),
                Instant.now(),
                null,
                null,
                Instant.now(),
                null,
                null,
                null,
                null,
                Instant.now(),
                Instant.now()
        );

        when(userRepository.findByIdAndTenantId(requesterId, tenantId))
                .thenReturn(Optional.of(requester));
        when(managedServiceRepository.findByIdAndTenantId(serviceId, tenantId))
                .thenReturn(Optional.of(managedService));
        when(teamRepository.findByIdAndTenantId(teamId, tenantId))
                .thenReturn(Optional.of(team));
        when(slaPolicyRepository.findByTenantIdAndManagedServiceIdAndPriorityAndActiveTrue(
                tenantId, serviceId, TicketPriority.HIGH
        )).thenReturn(Optional.of(slaPolicy));
        when(ticketRepository.save(any(Ticket.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(ticketMapper.toResponse(any(Ticket.class))).thenReturn(expected);

        Instant before = Instant.now();
        TicketResponse actual = ticketService.create(request, tenantId, requesterId);
        Instant after = Instant.now();

        assertSame(expected, actual);
        ArgumentCaptor<Ticket> captor = ArgumentCaptor.forClass(Ticket.class);
        verify(ticketRepository).save(captor.capture());
        Ticket created = captor.getValue();
        assertSame(requester, created.getRequester());
        assertSame(managedService, created.getService());
        assertSame(team, created.getAssignedTeam());
        assertSame(slaPolicy, created.getSlaPolicy());
        assertEquals("Error processing payment", created.getTitle());
        assertEquals("Payment returns error 500", created.getDescription());
        assertEquals(TicketType.INCIDENT, created.getType());
        assertEquals(TicketPriority.HIGH, created.getPriority());
        assertEquals(TicketStatus.OPEN, created.getStatus());
        assertEquals(Duration.ofMinutes(210), Duration.between(
                created.getFirstResponseDueAt(),
                created.getResolutionDueAt()
        ));
        assertTrue(!created.getFirstResponseDueAt().isBefore(before.plus(Duration.ofMinutes(30)))
                && !created.getFirstResponseDueAt().isAfter(after.plus(Duration.ofMinutes(30))));
        assertTrue(!created.getResolutionDueAt().isBefore(before.plus(Duration.ofMinutes(240)))
                && !created.getResolutionDueAt().isAfter(after.plus(Duration.ofMinutes(240))));
        verify(ticketHistoryService).record(
                created, requester, "TICKET_CREATED", null, null, null
        );
        ArgumentCaptor<TicketCreatedEvent> eventCaptor = ArgumentCaptor.forClass(
                TicketCreatedEvent.class
        );
        verify(applicationEventPublisher).publishEvent(eventCaptor.capture());
        assertEquals(created.getId(), eventCaptor.getValue().ticketId());
        assertEquals(tenantId, eventCaptor.getValue().tenantId());
    }

    @Test
    void shouldRejectRequesterOutsideJwtTenant() {
        UUID tenantId = UUID.randomUUID();
        UUID requesterId = UUID.randomUUID();
        when(userRepository.findByIdAndTenantId(requesterId, tenantId))
                .thenReturn(Optional.empty());

        assertThrows(UserNotFoundException.class, () -> ticketService.create(
                request(UUID.randomUUID(), UUID.randomUUID()), tenantId, requesterId
        ));

        verify(ticketRepository, never()).save(any());
        verifyNoInteractions(
                managedServiceRepository, teamRepository, slaPolicyRepository, ticketMapper
        );
    }

    @Test
    void shouldRejectManagedServiceOutsideJwtTenant() {
        UUID tenantId = UUID.randomUUID();
        UUID requesterId = UUID.randomUUID();
        UUID serviceId = UUID.randomUUID();
        Tenant tenant = tenant(tenantId);
        when(userRepository.findByIdAndTenantId(requesterId, tenantId))
                .thenReturn(Optional.of(user(tenant, requesterId)));
        when(managedServiceRepository.findByIdAndTenantId(serviceId, tenantId))
                .thenReturn(Optional.empty());

        assertThrows(ManagedServiceNotFoundException.class, () -> ticketService.create(
                request(serviceId, UUID.randomUUID()), tenantId, requesterId
        ));

        verify(ticketRepository, never()).save(any());
        verifyNoInteractions(teamRepository, slaPolicyRepository, ticketMapper);
    }

    @Test
    void shouldRejectTeamOutsideJwtTenant() {
        UUID tenantId = UUID.randomUUID();
        UUID requesterId = UUID.randomUUID();
        UUID serviceId = UUID.randomUUID();
        UUID teamId = UUID.randomUUID();
        Tenant tenant = tenant(tenantId);
        when(userRepository.findByIdAndTenantId(requesterId, tenantId))
                .thenReturn(Optional.of(user(tenant, requesterId)));
        when(managedServiceRepository.findByIdAndTenantId(serviceId, tenantId))
                .thenReturn(Optional.of(managedService(tenant, serviceId)));
        when(teamRepository.findByIdAndTenantId(teamId, tenantId))
                .thenReturn(Optional.empty());

        assertThrows(TeamNotFoundException.class, () -> ticketService.create(
                request(serviceId, teamId), tenantId, requesterId
        ));

        verify(ticketRepository, never()).save(any());
        verifyNoInteractions(slaPolicyRepository, ticketMapper);
    }

    @Test
    void shouldRejectTicketWithoutActiveSlaForServiceAndPriority() {
        UUID tenantId = UUID.randomUUID();
        UUID requesterId = UUID.randomUUID();
        UUID serviceId = UUID.randomUUID();
        UUID teamId = UUID.randomUUID();
        Tenant tenant = tenant(tenantId);
        when(userRepository.findByIdAndTenantId(requesterId, tenantId))
                .thenReturn(Optional.of(user(tenant, requesterId)));
        when(managedServiceRepository.findByIdAndTenantId(serviceId, tenantId))
                .thenReturn(Optional.of(managedService(tenant, serviceId)));
        when(teamRepository.findByIdAndTenantId(teamId, tenantId))
                .thenReturn(Optional.of(team(tenant, teamId)));
        when(slaPolicyRepository.findByTenantIdAndManagedServiceIdAndPriorityAndActiveTrue(
                tenantId, serviceId, TicketPriority.HIGH
        )).thenReturn(Optional.empty());

        assertThrows(SlaPolicyNotFoundException.class, () -> ticketService.create(
                request(serviceId, teamId), tenantId, requesterId
        ));

        verify(ticketRepository, never()).save(any());
        verifyNoInteractions(ticketMapper);
    }

    @Test
    void shouldCreateTicketWithoutInitialTeam() {
        UUID tenantId = UUID.randomUUID();
        UUID requesterId = UUID.randomUUID();
        UUID serviceId = UUID.randomUUID();
        Tenant tenant = tenant(tenantId);
        User requester = user(tenant, requesterId);
        ManagedService managedService = managedService(tenant, serviceId);
        SlaPolicy slaPolicy = new SlaPolicy(
                tenant, managedService, "High", TicketPriority.HIGH, 30, 240
        );
        CreateTicketRequest request = request(serviceId, null);
        when(userRepository.findByIdAndTenantId(requesterId, tenantId))
                .thenReturn(Optional.of(requester));
        when(managedServiceRepository.findByIdAndTenantId(serviceId, tenantId))
                .thenReturn(Optional.of(managedService));
        when(slaPolicyRepository.findByTenantIdAndManagedServiceIdAndPriorityAndActiveTrue(
                tenantId, serviceId, TicketPriority.HIGH
        )).thenReturn(Optional.of(slaPolicy));
        when(ticketRepository.save(any(Ticket.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        ticketService.create(request, tenantId, requesterId);

        ArgumentCaptor<Ticket> captor = ArgumentCaptor.forClass(Ticket.class);
        verify(ticketRepository).save(captor.capture());
        assertNull(captor.getValue().getAssignedTeam());
        verifyNoInteractions(teamRepository);
    }

    @Test
    void shouldListTicketsOnlyFromRequestedTenant() {
        UUID tenantId = UUID.randomUUID();
        var pageable = org.springframework.data.domain.PageRequest.of(0, 10);
        when(ticketRepository.findPageIds(tenantId, null, null, null, "", "", "created-desc", pageable))
                .thenReturn(org.springframework.data.domain.Page.empty(pageable));

        assertTrue(ticketService.findPage(tenantId, null, null, null, null, "created-desc", pageable).isEmpty());
        verify(ticketRepository).findPageIds(tenantId, null, null, null, "", "", "created-desc", pageable);
    }

    @Test
    void shouldUseRequesterScopeForCustomerListAndSummary() {
        UUID tenantId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        var pageable = org.springframework.data.domain.PageRequest.of(0, 10);
        when(ticketAuthorizationPolicy.currentAccess(tenantId))
                .thenReturn(new TicketAccess(customerId, TicketAccessScope.REQUESTED));
        when(ticketRepository.findAccessiblePageIds(
                tenantId, customerId, "REQUESTED", null, null, null,
                "", "", "created-desc", pageable))
                .thenReturn(org.springframework.data.domain.Page.empty(pageable));
        var projection = mock(com.opspilot.repository.TicketSummaryProjection.class);
        when(ticketRepository.summarizeAccessible(tenantId, customerId, "REQUESTED"))
                .thenReturn(projection);

        assertTrue(ticketService.findPage(
                tenantId, null, null, null, null, "created-desc", pageable).isEmpty());
        ticketService.summarize(tenantId);

        verify(ticketRepository).findAccessiblePageIds(
                tenantId, customerId, "REQUESTED", null, null, null,
                "", "", "created-desc", pageable);
        verify(ticketRepository).summarizeAccessible(tenantId, customerId, "REQUESTED");
        verify(ticketRepository, never()).findPageIds(
                any(), any(), any(), any(), any(), any(), any(), any());
        verify(ticketRepository, never()).summarize(any());
    }

    @Test
    void shouldMapOnlyFetchedPageInDatabaseOrderAndReadSummary() {
        UUID tenantId = UUID.randomUUID();
        UUID firstId = UUID.randomUUID();
        UUID secondId = UUID.randomUUID();
        Ticket first = mock(Ticket.class);
        Ticket second = mock(Ticket.class);
        TicketResponse firstResponse = mock(TicketResponse.class);
        TicketResponse secondResponse = mock(TicketResponse.class);
        when(first.getId()).thenReturn(firstId);
        when(second.getId()).thenReturn(secondId);
        var pageable = org.springframework.data.domain.PageRequest.of(1, 2);
        when(ticketRepository.findPageIds(tenantId, "OPEN", "HIGH", null,
                "erro", "erro", "priority-desc", pageable))
                .thenReturn(new org.springframework.data.domain.PageImpl<>(List.of(secondId, firstId), pageable, 5));
        when(ticketRepository.findByTenantIdAndIdIn(tenantId, List.of(secondId, firstId)))
                .thenReturn(List.of(first, second));
        when(ticketMapper.toResponse(first)).thenReturn(firstResponse);
        when(ticketMapper.toResponse(second)).thenReturn(secondResponse);
        var page = ticketService.findPage(tenantId, TicketStatus.OPEN, TicketPriority.HIGH,
                null, "  Erro  ", "priority-desc", pageable);
        assertEquals(List.of(secondResponse, firstResponse), page.getContent());
        assertEquals(5, page.getTotalElements());
        assertEquals(3, page.getTotalPages());
        var projection = mock(com.opspilot.repository.TicketSummaryProjection.class);
        when(ticketRepository.summarize(tenantId)).thenReturn(projection);
        when(projection.getTotal()).thenReturn(125L);
        when(projection.getActive()).thenReturn(80L);
        when(projection.getUrgent()).thenReturn(19L);
        assertEquals(125, ticketService.summarize(tenantId).total());
        assertEquals(80, ticketService.summarize(tenantId).active());
        assertEquals(19, ticketService.summarize(tenantId).urgent());
    }

    @Test
    void shouldFindTicketOnlyInsideRequestedTenant() {
        UUID tenantId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        Ticket ticket = mock(Ticket.class);
        TicketResponse expected = response();
        when(ticketRepository.findByIdAndTenantId(ticketId, tenantId))
                .thenReturn(Optional.of(ticket));
        when(ticketMapper.toResponse(ticket)).thenReturn(expected);

        assertSame(expected, ticketService.findTicketById(ticketId, tenantId));
    }

    @Test
    void shouldHideTicketOutsideRequestedTenant() {
        UUID tenantId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        when(ticketRepository.findByIdAndTenantId(ticketId, tenantId))
                .thenReturn(Optional.empty());

        assertThrows(
                TicketNotFoundException.class,
                () -> ticketService.findTicketById(ticketId, tenantId)
        );
        verifyNoInteractions(ticketMapper);
    }

    @Test
    void shouldUpdateTicketDetails() {
        UUID tenantId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        UUID actorId = UUID.randomUUID();
        Ticket ticket = mock(Ticket.class);
        User actor = mock(User.class);
        UpdateTicketRequest request = new UpdateTicketRequest(
                "Updated", "Updated description", TicketType.PROBLEM
        );
        when(ticketRepository.findByIdAndTenantId(ticketId, tenantId))
                .thenReturn(Optional.of(ticket));
        when(userRepository.findByIdAndTenantId(actorId, tenantId))
                .thenReturn(Optional.of(actor));
        when(ticket.getTitle()).thenReturn("Original");
        when(ticket.getDescription()).thenReturn("Original description");
        when(ticket.getType()).thenReturn(TicketType.INCIDENT);

        ticketService.updateTicket(ticketId, tenantId, actorId, request);

        verify(ticket).updateDetails("Updated", "Updated description", TicketType.PROBLEM);
        verify(ticketHistoryService).record(
                ticket, actor, "TITLE_CHANGED", "title", "Original", "Updated"
        );
        verify(ticketHistoryService).record(
                ticket, actor, "DESCRIPTION_CHANGED", "description",
                "Original description", "Updated description"
        );
        verify(ticketHistoryService).record(
                ticket, actor, "TYPE_CHANGED", "type", "INCIDENT", "PROBLEM"
        );
        verify(ticketMapper).toResponse(ticket);
    }

    @ParameterizedTest
    @EnumSource(value = TicketStatus.class, names = {"RESOLVED", "CLOSED", "CANCELLED"})
    void shouldRejectDetailUpdatesToFinalizedTicketWithoutHistoryOrEvent(TicketStatus status) {
        UUID tenantId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        UUID actorId = UUID.randomUUID();
        Ticket ticket = ticket(tenant(tenantId));
        finalizeTicket(ticket, status);
        when(ticketRepository.findByIdAndTenantId(ticketId, tenantId))
                .thenReturn(Optional.of(ticket));
        when(userRepository.findByIdAndTenantId(actorId, tenantId))
                .thenReturn(Optional.of(mock(User.class)));

        assertThrows(InvalidTicketStateException.class, () -> ticketService.updateTicket(
                ticketId, tenantId, actorId,
                new UpdateTicketRequest("Updated", "Original description", TicketType.INCIDENT)
        ));
        assertThrows(InvalidTicketStateException.class, () -> ticketService.updateTicket(
                ticketId, tenantId, actorId,
                new UpdateTicketRequest("Original title", "Original description", TicketType.INCIDENT)
        ));

        assertEquals(status, ticket.getStatus());
        assertEquals("Original title", ticket.getTitle());
        verifyNoInteractions(ticketHistoryService, applicationEventPublisher, ticketMapper);
    }

    @Test
    void shouldNotRecordHistoryForUnchangedTicketDetails() {
        UUID tenantId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        UUID actorId = UUID.randomUUID();
        Ticket ticket = mock(Ticket.class);
        User actor = mock(User.class);
        UpdateTicketRequest request = new UpdateTicketRequest(
                "Current", "Current description", TicketType.QUESTION
        );
        when(ticketRepository.findByIdAndTenantId(ticketId, tenantId))
                .thenReturn(Optional.of(ticket));
        when(userRepository.findByIdAndTenantId(actorId, tenantId))
                .thenReturn(Optional.of(actor));
        when(ticket.getTitle()).thenReturn(request.title());
        when(ticket.getDescription()).thenReturn(request.description());
        when(ticket.getType()).thenReturn(request.type());

        ticketService.updateTicket(ticketId, tenantId, actorId, request);

        verify(ticket).updateDetails(
                request.title(), request.description(), request.type()
        );
        verifyNoInteractions(ticketHistoryService);
    }

    @Test
    void shouldChangePriorityAndReapplySlaForSameService() {
        UUID tenantId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        UUID actorId = UUID.randomUUID();
        UUID serviceId = UUID.randomUUID();
        Ticket ticket = mock(Ticket.class);
        User actor = mock(User.class);
        ManagedService managedService = mock(ManagedService.class);
        SlaPolicy slaPolicy = mock(SlaPolicy.class);
        when(ticketRepository.findByIdAndTenantId(ticketId, tenantId))
                .thenReturn(Optional.of(ticket));
        when(ticket.getPriority()).thenReturn(TicketPriority.HIGH);
        when(userRepository.findByIdAndTenantId(actorId, tenantId))
                .thenReturn(Optional.of(actor));
        when(ticket.getService()).thenReturn(managedService);
        when(managedService.getId()).thenReturn(serviceId);
        when(slaPolicyRepository.findByTenantIdAndManagedServiceIdAndPriorityAndActiveTrue(
                tenantId, serviceId, TicketPriority.CRITICAL
        )).thenReturn(Optional.of(slaPolicy));

        ticketService.changePriority(
                ticketId, tenantId, actorId, TicketPriority.CRITICAL
        );

        verify(ticket).changePriority(TicketPriority.CRITICAL);
        verify(ticket).applySla(slaPolicy);
        verify(ticketHistoryService).record(
                ticket, actor, "PRIORITY_CHANGED", "priority", "HIGH", "CRITICAL"
        );
        verify(ticketMapper).toResponse(ticket);
    }

    @Test
    void shouldPreservePriorityWhenNoActiveSlaExists() {
        UUID tenantId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        UUID actorId = UUID.randomUUID();
        UUID serviceId = UUID.randomUUID();
        Ticket ticket = mock(Ticket.class);
        User actor = mock(User.class);
        ManagedService managedService = mock(ManagedService.class);
        when(ticketRepository.findByIdAndTenantId(ticketId, tenantId))
                .thenReturn(Optional.of(ticket));
        when(ticket.getPriority()).thenReturn(TicketPriority.HIGH);
        when(userRepository.findByIdAndTenantId(actorId, tenantId))
                .thenReturn(Optional.of(actor));
        when(ticket.getService()).thenReturn(managedService);
        when(managedService.getId()).thenReturn(serviceId);
        when(slaPolicyRepository.findByTenantIdAndManagedServiceIdAndPriorityAndActiveTrue(
                tenantId, serviceId, TicketPriority.CRITICAL
        )).thenReturn(Optional.empty());

        assertThrows(SlaPolicyNotFoundException.class, () -> ticketService.changePriority(
                ticketId, tenantId, actorId, TicketPriority.CRITICAL
        ));

        verify(ticket, never()).changePriority(any());
        verify(ticket, never()).applySla(any());
        verifyNoInteractions(ticketHistoryService);
        verifyNoInteractions(ticketMapper);
    }

    @Test
    void shouldIgnoreUnchangedPriorityWithoutLookingUpActorOrSla() {
        UUID tenantId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        UUID actorId = UUID.randomUUID();
        Ticket ticket = mock(Ticket.class);
        when(ticketRepository.findByIdAndTenantId(ticketId, tenantId))
                .thenReturn(Optional.of(ticket));
        when(ticket.getPriority()).thenReturn(TicketPriority.HIGH);

        ticketService.changePriority(ticketId, tenantId, actorId, TicketPriority.HIGH);

        verify(ticket, never()).changePriority(any());
        verifyNoInteractions(
                userRepository, slaPolicyRepository, ticketHistoryService
        );
        verify(ticketMapper).toResponse(ticket);
    }

    @ParameterizedTest
    @EnumSource(value = TicketStatus.class, names = {"RESOLVED", "CLOSED", "CANCELLED"})
    void shouldRejectPriorityChangesToFinalizedTicketIncludingUnchangedValue(TicketStatus status) {
        UUID tenantId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        UUID actorId = UUID.randomUUID();
        Ticket ticket = ticket(tenant(tenantId));
        finalizeTicket(ticket, status);
        when(ticketRepository.findByIdAndTenantId(ticketId, tenantId))
                .thenReturn(Optional.of(ticket));

        assertThrows(InvalidTicketStateException.class, () -> ticketService.changePriority(
                ticketId, tenantId, actorId, TicketPriority.HIGH
        ));
        assertThrows(InvalidTicketStateException.class, () -> ticketService.changePriority(
                ticketId, tenantId, actorId, TicketPriority.CRITICAL
        ));

        assertEquals(TicketPriority.HIGH, ticket.getPriority());
        verifyNoInteractions(userRepository, slaPolicyRepository, ticketHistoryService, ticketMapper);
    }

    @Test
    void shouldMapNonResolutionStatusesToExplicitDomainActions() {
        UUID tenantId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        UUID actorId = UUID.randomUUID();
        Ticket ticket = mock(Ticket.class);
        User actor = mock(User.class);
        when(ticketRepository.findByIdAndTenantId(ticketId, tenantId))
                .thenReturn(Optional.of(ticket));
        when(userRepository.findByIdAndTenantId(actorId, tenantId))
                .thenReturn(Optional.of(actor));
        when(ticket.getStatus()).thenReturn(
                TicketStatus.RESOLVED,
                TicketStatus.OPEN,
                TicketStatus.ASSIGNED,
                TicketStatus.IN_PROGRESS,
                TicketStatus.RESOLVED,
                TicketStatus.OPEN
        );

        ticketService.changeStatus(ticketId, tenantId, actorId, TicketStatus.OPEN);
        ticketService.changeStatus(ticketId, tenantId, actorId, TicketStatus.ASSIGNED);
        ticketService.changeStatus(ticketId, tenantId, actorId, TicketStatus.IN_PROGRESS);
        ticketService.changeStatus(ticketId, tenantId, actorId, TicketStatus.WAITING_FOR_CUSTOMER);
        ticketService.changeStatus(ticketId, tenantId, actorId, TicketStatus.CLOSED);
        ticketService.changeStatus(ticketId, tenantId, actorId, TicketStatus.CANCELLED);

        verify(ticket).reopen();
        verify(ticket).markAssigned();
        verify(ticket).startProgress();
        verify(ticket).waitForCustomer();
        verify(ticket).close();
        verify(ticket).cancel();
        verify(ticketHistoryService).record(
                ticket, actor, "STATUS_CHANGED", "status", "RESOLVED", "OPEN"
        );
        verify(ticketHistoryService).record(
                ticket, actor, "STATUS_CHANGED", "status", "RESOLVED", "CLOSED"
        );
    }

    @Test
    void shouldRequireDedicatedEndpointToResolveTicket() {
        assertThrows(InvalidTicketStateException.class, () ->
                ticketService.changeStatus(
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        TicketStatus.RESOLVED
                ));

        verifyNoInteractions(
                ticketRepository,
                userRepository,
                ticketHistoryService,
                ticketMapper
        );
    }

    @Test
    void shouldResolveActiveTicketAndRecordDescriptionInHistory() {
        UUID tenantId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        UUID actorId = UUID.randomUUID();
        Ticket ticket = mock(Ticket.class);
        User actor = mock(User.class);
        TicketResponse expected = response();
        when(ticketRepository.findByIdAndTenantId(ticketId, tenantId))
                .thenReturn(Optional.of(ticket));
        when(userRepository.findByIdAndTenantId(actorId, tenantId))
                .thenReturn(Optional.of(actor));
        when(ticket.getStatus()).thenReturn(TicketStatus.IN_PROGRESS);
        Tenant tenant = mock(Tenant.class);
        when(tenant.getId()).thenReturn(tenantId);
        when(ticket.getTenant()).thenReturn(tenant);
        when(ticket.getResolutionDescription()).thenReturn("Applied the permanent fix");
        when(ticketMapper.toResponse(ticket)).thenReturn(expected);

        TicketResponse actual = ticketService.resolveTicket(
                ticketId,
                tenantId,
                actorId,
                " Applied the permanent fix "
        );

        assertSame(expected, actual);
        verify(ticket).resolve(" Applied the permanent fix ");
        verify(applicationEventPublisher).publishEvent(
                new com.opspilot.messaging.event.TicketResolvedEvent(tenantId, ticketId)
        );
        verify(ticketHistoryService).record(
                ticket,
                actor,
                "STATUS_CHANGED",
                "status",
                "IN_PROGRESS",
                "RESOLVED"
        );
        verify(ticketHistoryService).record(
                ticket,
                actor,
                "TICKET_RESOLVED",
                "resolutionDescription",
                null,
                "Applied the permanent fix"
        );
    }

    @ParameterizedTest
    @EnumSource(
            value = TicketStatus.class,
            names = {"RESOLVED", "CLOSED", "CANCELLED"}
    )
    void shouldRejectResolutionFromTerminalStatus(TicketStatus status) {
        UUID tenantId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        UUID actorId = UUID.randomUUID();
        Ticket ticket = mock(Ticket.class);
        when(ticketRepository.findByIdAndTenantId(ticketId, tenantId))
                .thenReturn(Optional.of(ticket));
        when(userRepository.findByIdAndTenantId(actorId, tenantId))
                .thenReturn(Optional.of(mock(User.class)));
        when(ticket.getStatus()).thenReturn(status);

        assertThrows(InvalidTicketStateException.class, () ->
                ticketService.resolveTicket(
                        ticketId,
                        tenantId,
                        actorId,
                        "Applied the permanent fix"
                ));

        verify(ticket, never()).resolve(any());
        verifyNoInteractions(ticketHistoryService, ticketMapper);
    }

    @Test
    void shouldIgnoreUnchangedStatusWithoutLookingUpActor() {
        UUID tenantId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        UUID actorId = UUID.randomUUID();
        Ticket ticket = mock(Ticket.class);
        when(ticketRepository.findByIdAndTenantId(ticketId, tenantId))
                .thenReturn(Optional.of(ticket));
        when(ticket.getStatus()).thenReturn(TicketStatus.IN_PROGRESS);

        ticketService.changeStatus(
                ticketId, tenantId, actorId, TicketStatus.IN_PROGRESS
        );

        verifyNoInteractions(userRepository, ticketHistoryService);
        verify(ticketMapper).toResponse(ticket);
    }

    @ParameterizedTest
    @EnumSource(value = TicketStatus.class, names = {"OPEN", "CLOSED"})
    void shouldReopenOrCloseResolvedTicket(TicketStatus targetStatus) {
        UUID tenantId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        UUID actorId = UUID.randomUUID();
        Ticket ticket = ticket(tenant(tenantId));
        ticket.resolve("Applied the fix");
        User actor = mock(User.class);
        when(ticketRepository.findByIdAndTenantId(ticketId, tenantId))
                .thenReturn(Optional.of(ticket));
        when(userRepository.findByIdAndTenantId(actorId, tenantId))
                .thenReturn(Optional.of(actor));

        ticketService.changeStatus(ticketId, tenantId, actorId, targetStatus);

        assertEquals(targetStatus, ticket.getStatus());
        if (targetStatus == TicketStatus.OPEN) {
            assertNull(ticket.getResolutionDescription());
            assertNull(ticket.getResolvedAt());
        } else {
            assertEquals("Applied the fix", ticket.getResolutionDescription());
            assertTrue(ticket.getClosedAt() != null);
        }
        verify(ticketHistoryService).record(
                ticket, actor, "STATUS_CHANGED", "status", "RESOLVED", targetStatus.name()
        );
    }

    @ParameterizedTest
    @EnumSource(value = TicketStatus.class,
            names = {"OPEN", "ASSIGNED", "IN_PROGRESS", "WAITING_FOR_CUSTOMER"})
    void shouldCloseActiveTicketDirectly(TicketStatus startingStatus) {
        UUID tenantId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        UUID actorId = UUID.randomUUID();
        Ticket ticket = ticket(tenant(tenantId));
        switch (startingStatus) {
            case ASSIGNED -> ticket.markAssigned();
            case IN_PROGRESS -> ticket.startProgress();
            case WAITING_FOR_CUSTOMER -> ticket.waitForCustomer();
            default -> { }
        }
        User actor = mock(User.class);
        when(ticketRepository.findByIdAndTenantId(ticketId, tenantId))
                .thenReturn(Optional.of(ticket));
        when(userRepository.findByIdAndTenantId(actorId, tenantId))
                .thenReturn(Optional.of(actor));

        ticketService.changeStatus(ticketId, tenantId, actorId, TicketStatus.CLOSED);

        assertEquals(TicketStatus.CLOSED, ticket.getStatus());
        assertTrue(ticket.getClosedAt() != null);
        verify(ticketHistoryService).record(
                ticket, actor, "STATUS_CHANGED", "status", startingStatus.name(), "CLOSED"
        );
    }

    @ParameterizedTest
    @EnumSource(value = TicketStatus.class, names = {"CLOSED", "CANCELLED"})
    void shouldRejectReopeningClosedOrCancelledTicketWithoutHistory(TicketStatus status) {
        UUID tenantId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        UUID actorId = UUID.randomUUID();
        Ticket ticket = ticket(tenant(tenantId));
        finalizeTicket(ticket, status);
        when(ticketRepository.findByIdAndTenantId(ticketId, tenantId))
                .thenReturn(Optional.of(ticket));
        when(userRepository.findByIdAndTenantId(actorId, tenantId))
                .thenReturn(Optional.of(mock(User.class)));

        assertThrows(InvalidTicketStateException.class, () -> ticketService.changeStatus(
                ticketId, tenantId, actorId, TicketStatus.OPEN
        ));

        assertEquals(status, ticket.getStatus());
        verifyNoInteractions(ticketHistoryService, ticketMapper);
    }

    @ParameterizedTest
    @EnumSource(value = TicketStatus.class, names = {"CLOSED", "CANCELLED"})
    void shouldTreatSameFinalStatusAsNoOp(TicketStatus status) {
        UUID tenantId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        Ticket ticket = ticket(tenant(tenantId));
        finalizeTicket(ticket, status);
        when(ticketRepository.findByIdAndTenantId(ticketId, tenantId))
                .thenReturn(Optional.of(ticket));

        ticketService.changeStatus(ticketId, tenantId, UUID.randomUUID(), status);

        assertEquals(status, ticket.getStatus());
        verifyNoInteractions(userRepository, ticketHistoryService);
        verify(ticketMapper).toResponse(ticket);
    }

    @Test
    void shouldAssignUserInsideRequestedTenant() {
        UUID tenantId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        UUID actorId = UUID.randomUUID();
        UUID assigneeId = UUID.randomUUID();
        Ticket ticket = mock(Ticket.class);
        User actor = mock(User.class);
        User assignee = mock(User.class);
        when(ticketRepository.findByIdAndTenantId(ticketId, tenantId))
                .thenReturn(Optional.of(ticket));
        when(userRepository.findByIdAndTenantId(actorId, tenantId))
                .thenReturn(Optional.of(actor));
        when(userRepository.findByIdAndTenantId(assigneeId, tenantId))
                .thenReturn(Optional.of(assignee));
        when(assignee.getName()).thenReturn("New assignee");

        ticketService.assignUser(ticketId, tenantId, actorId, assigneeId);

        verify(ticket).assignTo(assignee);
        verify(ticketHistoryService).record(
                ticket, actor, "ASSIGNEE_CHANGED", "assignee", null, "New assignee"
        );
        verify(ticketMapper).toResponse(ticket);
    }

    @Test
    void shouldAssignTeamInsideRequestedTenant() {
        UUID tenantId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        UUID actorId = UUID.randomUUID();
        UUID teamId = UUID.randomUUID();
        Ticket ticket = mock(Ticket.class);
        User actor = mock(User.class);
        Team team = mock(Team.class);
        when(ticketRepository.findByIdAndTenantId(ticketId, tenantId))
                .thenReturn(Optional.of(ticket));
        when(userRepository.findByIdAndTenantId(actorId, tenantId))
                .thenReturn(Optional.of(actor));
        when(teamRepository.findByIdAndTenantId(teamId, tenantId))
                .thenReturn(Optional.of(team));
        when(team.getName()).thenReturn("New team");

        ticketService.assignTeam(ticketId, tenantId, actorId, teamId);

        verify(ticket).assignTo(team);
        verify(ticketHistoryService).record(
                ticket, actor, "TEAM_CHANGED", "team", null, "New team"
        );
        verify(ticketMapper).toResponse(ticket);
    }

    @ParameterizedTest
    @EnumSource(value = TicketStatus.class, names = {"RESOLVED", "CLOSED", "CANCELLED"})
    void shouldRejectUserAssignmentToFinalizedTicketIncludingSameAssignee(TicketStatus status) {
        UUID tenantId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        UUID actorId = UUID.randomUUID();
        UUID assigneeId = UUID.randomUUID();
        Tenant tenant = tenant(tenantId);
        Ticket ticket = ticket(tenant);
        User assignee = user(tenant, assigneeId);
        ticket.assignTo(assignee);
        finalizeTicket(ticket, status);
        when(ticketRepository.findByIdAndTenantId(ticketId, tenantId))
                .thenReturn(Optional.of(ticket));

        assertThrows(InvalidTicketStateException.class, () -> ticketService.assignUser(
                ticketId, tenantId, actorId, assigneeId
        ));
        assertThrows(InvalidTicketStateException.class, () -> ticketService.assignUser(
                ticketId, tenantId, actorId, UUID.randomUUID()
        ));

        assertSame(assignee, ticket.getAssignedUser());
        verifyNoInteractions(userRepository, ticketHistoryService, ticketMapper);
    }

    @ParameterizedTest
    @EnumSource(value = TicketStatus.class, names = {"RESOLVED", "CLOSED", "CANCELLED"})
    void shouldRejectTeamAssignmentToFinalizedTicketIncludingSameTeam(TicketStatus status) {
        UUID tenantId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        UUID actorId = UUID.randomUUID();
        UUID teamId = UUID.randomUUID();
        Tenant tenant = tenant(tenantId);
        Ticket ticket = ticket(tenant);
        Team team = team(tenant, teamId);
        ticket.assignTo(team);
        finalizeTicket(ticket, status);
        when(ticketRepository.findByIdAndTenantId(ticketId, tenantId))
                .thenReturn(Optional.of(ticket));

        assertThrows(InvalidTicketStateException.class, () -> ticketService.assignTeam(
                ticketId, tenantId, actorId, teamId
        ));
        assertThrows(InvalidTicketStateException.class, () -> ticketService.assignTeam(
                ticketId, tenantId, actorId, UUID.randomUUID()
        ));

        assertSame(team, ticket.getAssignedTeam());
        verifyNoInteractions(userRepository, teamRepository, ticketHistoryService, ticketMapper);
    }

    @ParameterizedTest
    @EnumSource(value = TicketStatus.class, names = {"RESOLVED", "CLOSED", "CANCELLED"})
    void shouldRejectTypeChangesToFinalizedTicketIncludingUnchangedValue(TicketStatus status) {
        UUID tenantId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        UUID actorId = UUID.randomUUID();
        Ticket ticket = ticket(tenant(tenantId));
        finalizeTicket(ticket, status);
        when(ticketRepository.findByIdAndTenantId(ticketId, tenantId))
                .thenReturn(Optional.of(ticket));

        assertThrows(InvalidTicketStateException.class, () -> ticketService.changeType(
                ticketId, tenantId, actorId, TicketType.INCIDENT
        ));
        assertThrows(InvalidTicketStateException.class, () -> ticketService.changeType(
                ticketId, tenantId, actorId, TicketType.PROBLEM
        ));

        assertEquals(TicketType.INCIDENT, ticket.getType());
        verifyNoInteractions(userRepository, ticketHistoryService, ticketMapper);
    }

    private Ticket ticket(Tenant tenant) {
        return new Ticket(
                user(tenant, UUID.randomUUID()),
                "Original title",
                "Original description",
                TicketType.INCIDENT,
                TicketPriority.HIGH
        );
    }

    private void finalizeTicket(Ticket ticket, TicketStatus status) {
        switch (status) {
            case RESOLVED -> ticket.resolve("Applied the fix");
            case CLOSED -> ticket.close();
            case CANCELLED -> ticket.cancel();
            default -> throw new IllegalArgumentException("Expected a finalized ticket status");
        }
    }

    private CreateTicketRequest request(UUID serviceId, UUID teamId) {
        return new CreateTicketRequest(
                "Error processing payment",
                "Payment returns error 500",
                TicketType.INCIDENT,
                TicketPriority.HIGH,
                serviceId,
                teamId
        );
    }

    private TicketResponse response() {
        Instant now = Instant.now();
        return new TicketResponse(
                UUID.randomUUID(),
                "Ticket",
                "Description",
                TicketType.INCIDENT,
                TicketPriority.HIGH,
                TicketStatus.OPEN,
                UUID.randomUUID(),
                UUID.randomUUID(),
                null,
                null,
                UUID.randomUUID(),
                now,
                null,
                null,
                now,
                null,
                null,
                null,
                null,
                now,
                now
        );
    }

    private Tenant tenant(UUID id) {
        Tenant tenant = new Tenant("Tenant", "ticket-tenant-" + id);
        ReflectionTestUtils.setField(tenant, "id", id);
        return tenant;
    }

    private User user(Tenant tenant, UUID id) {
        User user = new User(
                tenant,
                "Requester",
                "requester@example.com",
                "password-hash",
                UserStatus.ACTIVE
        );
        ReflectionTestUtils.setField(user, "id", id);
        return user;
    }

    private ManagedService managedService(Tenant tenant, UUID id) {
        ManagedService managedService = new ManagedService(tenant, "Payments", null);
        ReflectionTestUtils.setField(managedService, "id", id);
        return managedService;
    }

    private Team team(Tenant tenant, UUID id) {
        Team team = new Team(tenant, "Payments Support", null);
        ReflectionTestUtils.setField(team, "id", id);
        return team;
    }
}
