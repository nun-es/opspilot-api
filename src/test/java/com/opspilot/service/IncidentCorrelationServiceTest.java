package com.opspilot.service;

import com.opspilot.ai.OllamaEmbeddingProvider;
import com.opspilot.enums.IncidentAssociationSource;
import com.opspilot.enums.TicketPriority;
import com.opspilot.enums.TicketType;
import com.opspilot.enums.UserStatus;
import com.opspilot.exception.AiProviderTransientException;
import com.opspilot.exception.TicketNotFoundException;
import com.opspilot.model.Incident;
import com.opspilot.model.IncidentHistory;
import com.opspilot.model.IncidentTicket;
import com.opspilot.model.ManagedService;
import com.opspilot.model.Tenant;
import com.opspilot.model.Ticket;
import com.opspilot.model.TicketActiveEmbedding;
import com.opspilot.model.User;
import com.opspilot.repository.ActiveSimilarTicketProjection;
import com.opspilot.repository.IncidentHistoryRepository;
import com.opspilot.repository.IncidentRepository;
import com.opspilot.repository.IncidentTicketRepository;
import com.opspilot.repository.TicketActiveEmbeddingRepository;
import com.opspilot.repository.TicketRepository;
import com.opspilot.support.RecordingTransactionManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class IncidentCorrelationServiceTest {

    @Mock
    private TicketRepository ticketRepository;
    @Mock
    private TicketActiveEmbeddingRepository embeddingRepository;
    @Mock
    private IncidentRepository incidentRepository;
    @Mock
    private IncidentTicketRepository incidentTicketRepository;
    @Mock
    private IncidentHistoryRepository historyRepository;
    @Mock
    private OllamaEmbeddingProvider embeddingProvider;
    @Mock
    private IncidentRealtimeService realtimeService;

    private final RecordingTransactionManager transactions = new RecordingTransactionManager();
    private IncidentCorrelationService service;
    private Tenant tenant;
    private ManagedService managedService;
    private Ticket source;
    private List<Ticket> tickets;

    @BeforeEach
    void setup() {
        service = new IncidentCorrelationService(
                ticketRepository,
                embeddingRepository,
                incidentRepository,
                incidentTicketRepository,
                historyRepository,
                embeddingProvider,
                realtimeService,
                transactions.template()
        );
        ReflectionTestUtils.setField(service, "minSimilarity", 0.80d);
        ReflectionTestUtils.setField(service, "minimumTickets", 3);
        ReflectionTestUtils.setField(service, "windowHours", 24L);
        ReflectionTestUtils.setField(service, "maxCandidates", 20);
        ReflectionTestUtils.setField(service, "requireSameService", true);

        tenant = new Tenant("Acme", "acme-correlation");
        ReflectionTestUtils.setField(tenant, "id", UUID.randomUUID());
        managedService = new ManagedService(tenant, "Payments", null);
        ReflectionTestUtils.setField(managedService, "id", UUID.randomUUID());

        tickets = List.of(
                ticket("Card declined"),
                ticket("POS checkout fails"),
                ticket("Transactions refused")
        );
        source = tickets.get(0);

        lenient().when(ticketRepository.findByIdAndTenantId(source.getId(), tenant.getId()))
                .thenReturn(Optional.of(source));
        lenient().when(ticketRepository.findForEmbeddingByIdAndTenant_Id(source.getId(), tenant.getId()))
                .thenReturn(Optional.of(source));
        lenient().when(embeddingRepository.findByTenantIdAndTicketId(tenant.getId(), source.getId()))
                .thenReturn(Optional.empty());
        lenient().when(embeddingProvider.modelName()).thenReturn("nomic");
        lenient().when(embeddingProvider.generateEmbedding(anyString())).thenReturn(vector());
    }

    @Test
    void createsSuggestionForThreeRelatedActiveTickets() {
        when(embeddingRepository.findSimilarActive(
                eq(tenant.getId()),
                eq(source.getId()),
                anyString(),
                eq("nomic"),
                any(),
                eq(0.80d),
                eq(20)
        )).thenReturn(List.of(match(tickets.get(1), 0.91), match(tickets.get(2), 0.86)));
        when(incidentRepository.findActiveContainingAny(eq(tenant.getId()), anyCollection()))
                .thenReturn(List.of());
        when(incidentRepository.save(any())).thenAnswer(invocation -> {
            Incident incident = invocation.getArgument(0);
            ReflectionTestUtils.setField(incident, "id", UUID.randomUUID());
            return incident;
        });
        when(ticketRepository.findByTenantIdAndIdIn(eq(tenant.getId()), anyList()))
                .thenReturn(tickets);
        when(incidentTicketRepository.countByTenantIdAndIncidentId(any(), any()))
                .thenReturn(3L);

        service.process(tenant.getId(), source.getId());

        verify(incidentRepository).lockTenant(tenant.getId());
        verify(incidentRepository).save(any(Incident.class));
        verify(incidentTicketRepository, times(3)).save(any(IncidentTicket.class));
        verify(historyRepository, atLeast(4)).save(any(IncidentHistory.class));
    }

    @Test
    void doesNotCreateWhenMinimumGroupIsNotReached() {
        whenSimilarTicketsAre(match(tickets.get(1), 0.91));

        service.process(tenant.getId(), source.getId());

        verify(incidentRepository).lockTenant(tenant.getId());
        verify(incidentRepository, never()).save(any());
    }

    @Test
    void duplicateEventDoesNotDuplicateIncidentOrLinks() {
        whenSimilarTicketsAre(match(tickets.get(1), 0.91), match(tickets.get(2), 0.86));
        Incident existing = incident("Existing");
        when(incidentRepository.findActiveContainingAny(eq(tenant.getId()), anyCollection()))
                .thenReturn(List.of(existing));
        when(ticketRepository.findByTenantIdAndIdIn(eq(tenant.getId()), anyList()))
                .thenReturn(tickets);
        when(incidentTicketRepository.existsByTenantIdAndIncidentIdAndTicketId(
                eq(tenant.getId()),
                eq(existing.getId()),
                any()
        )).thenReturn(true);
        when(incidentTicketRepository.countByTenantIdAndIncidentId(any(), any()))
                .thenReturn(3L);

        service.process(tenant.getId(), source.getId());

        verify(incidentRepository, never()).save(any());
        verify(incidentTicketRepository, never()).save(any());
    }

    @Test
    void acquiresTenantLockBeforeCheckingExistingGroups() {
        whenSimilarTicketsAre(match(tickets.get(1), 0.91), match(tickets.get(2), 0.86));
        Incident confirmed = incident("Confirmed");
        confirmed.confirm(user());
        when(incidentRepository.findActiveContainingAny(eq(tenant.getId()), anyCollection()))
                .thenReturn(List.of(confirmed));

        service.process(tenant.getId(), source.getId());

        InOrder order = inOrder(incidentRepository);
        order.verify(incidentRepository).lockTenant(tenant.getId());
        order.verify(incidentRepository)
                .findActiveContainingAny(eq(tenant.getId()), anyCollection());
        verify(incidentTicketRepository, never()).save(any());
    }

    @Test
    void ollamaFailureIsPropagatedForRabbitRetryAndDoesNotAffectTicket() {
        when(embeddingProvider.generateEmbedding(anyString()))
                .thenThrow(new AiProviderTransientException("offline", new RuntimeException()));

        assertThrows(
                AiProviderTransientException.class,
                () -> service.process(tenant.getId(), source.getId())
        );

        verify(incidentRepository, never()).save(any());
        verify(embeddingRepository, never()).save(any());
    }

    @Test
    void terminalTicketIsRemovedOnlyFromAutomaticSuggestions() {
        source.cancel();
        TicketActiveEmbedding embedding = mock(TicketActiveEmbedding.class);
        when(embeddingRepository.findByTenantIdAndTicketId(tenant.getId(), source.getId()))
                .thenReturn(Optional.of(embedding));
        Incident suggestion = incident("Suggestion");
        IncidentTicket link = new IncidentTicket(
                suggestion,
                source,
                IncidentAssociationSource.AUTOMATIC,
                0.9
        );
        when(incidentTicketRepository.findAllByTenantIdAndTicketIdOrderByAssociatedAtDesc(
                tenant.getId(),
                source.getId()
        )).thenReturn(List.of(link));
        when(incidentRepository.findByIdAndTenantId(suggestion.getId(), tenant.getId()))
                .thenReturn(Optional.of(suggestion));

        service.process(tenant.getId(), source.getId());

        verify(embeddingRepository).delete(embedding);
        verify(incidentTicketRepository).delete(link);
        verify(embeddingProvider, never()).generateEmbedding(anyString());
    }

    private void whenSimilarTicketsAre(ActiveSimilarTicketProjection... matches) {
        when(embeddingRepository.findSimilarActive(
                any(),
                any(),
                anyString(),
                anyString(),
                any(),
                anyDouble(),
                anyInt()
        )).thenReturn(List.of(matches));
    }

    private Incident incident(String title) {
        Incident incident = new Incident(tenant, managedService, title, "Description", "Rules");
        ReflectionTestUtils.setField(incident, "id", UUID.randomUUID());
        return incident;
    }

    private Ticket ticket(String title) {
        Ticket ticket = new Ticket(
                user(),
                title,
                "Payment operation unavailable",
                TicketType.INCIDENT,
                TicketPriority.HIGH
        );
        ReflectionTestUtils.setField(ticket, "id", UUID.randomUUID());
        ticket.relateTo(managedService);
        return ticket;
    }

    private User user() {
        User user = new User(
                tenant,
                "User",
                "u" + UUID.randomUUID() + "@acme.test",
                "hash",
                UserStatus.ACTIVE
        );
        ReflectionTestUtils.setField(user, "id", UUID.randomUUID());
        return user;
    }

    private List<Double> vector() {
        List<Double> values = new ArrayList<>(Collections.nCopies(768, 0d));
        values.set(0, 1d);
        return values;
    }

    private ActiveSimilarTicketProjection match(Ticket ticket, double similarity) {
        return new ActiveSimilarTicketProjection() {
            @Override
            public UUID getTicketId() {
                return ticket.getId();
            }

            @Override
            public UUID getServiceId() {
                return managedService.getId();
            }

            @Override
            public String getTitle() {
                return ticket.getTitle();
            }

            @Override
            public Double getSimilarity() {
                return similarity;
            }

            @Override
            public Instant getCreatedAt() {
                return Instant.now();
            }
        };
    }

    @Test
    void shouldReportMissingTicketAsTicketNotFound() {
        when(ticketRepository.findByIdAndTenantId(source.getId(), tenant.getId()))
                .thenReturn(Optional.empty());

        assertThrows(
                TicketNotFoundException.class,
                () -> service.process(tenant.getId(), source.getId())
        );

        verify(incidentRepository, never()).lockTenant(any());
        verify(embeddingProvider, never()).generateEmbedding(anyString());
    }

    @Test
    void generatesEmbeddingWithoutTransactionAndBeforeTakingLocks() {
        whenSimilarTicketsAre(match(tickets.get(1), 0.91));
        when(embeddingProvider.generateEmbedding(anyString())).thenAnswer(invocation -> {
            assertFalse(transactions.inTransaction(), "Ollama must be called outside a transaction");
            return vector();
        });

        service.process(tenant.getId(), source.getId());

        InOrder order = inOrder(embeddingProvider, ticketRepository, incidentRepository);
        order.verify(embeddingProvider).generateEmbedding(anyString());
        order.verify(ticketRepository).findForEmbeddingByIdAndTenant_Id(source.getId(), tenant.getId());
        order.verify(incidentRepository).lockTenant(tenant.getId());
        verify(embeddingRepository).save(any(TicketActiveEmbedding.class));
    }

    @Test
    void ticketClosedWhileEmbeddingIsGeneratedIsForgottenInsteadOfIndexed() {
        when(embeddingProvider.generateEmbedding(anyString())).thenAnswer(invocation -> {
            source.cancel();
            return vector();
        });

        service.process(tenant.getId(), source.getId());

        verify(embeddingRepository, never()).save(any());
        verify(embeddingRepository, never()).findSimilarActive(
                any(), any(), anyString(), anyString(), any(), anyDouble(), anyInt());
    }
}
