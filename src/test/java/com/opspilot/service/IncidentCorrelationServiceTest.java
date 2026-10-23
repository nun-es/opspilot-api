package com.opspilot.service;

import com.opspilot.ai.OllamaEmbeddingProvider;
import com.opspilot.enums.*;
import com.opspilot.exception.AiProviderTransientException;
import com.opspilot.model.*;
import com.opspilot.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.*;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.util.*;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class IncidentCorrelationServiceTest {
    @Mock TicketRepository ticketRepository; @Mock TicketActiveEmbeddingRepository embeddingRepository;
    @Mock IncidentRepository incidentRepository; @Mock IncidentTicketRepository incidentTicketRepository;
    @Mock IncidentHistoryRepository historyRepository; @Mock OllamaEmbeddingProvider embeddingProvider;
    @Mock IncidentRealtimeService realtimeService;
    IncidentCorrelationService service; Tenant tenant; ManagedService managedService; Ticket source; List<Ticket> tickets;

    @BeforeEach void setup(){service=new IncidentCorrelationService(ticketRepository,embeddingRepository,incidentRepository,incidentTicketRepository,historyRepository,embeddingProvider,realtimeService);ReflectionTestUtils.setField(service,"minSimilarity",0.80d);ReflectionTestUtils.setField(service,"minimumTickets",3);ReflectionTestUtils.setField(service,"windowHours",24L);ReflectionTestUtils.setField(service,"maxCandidates",20);ReflectionTestUtils.setField(service,"requireSameService",true);tenant=new Tenant("Acme","acme-correlation");ReflectionTestUtils.setField(tenant,"id",UUID.randomUUID());managedService=new ManagedService(tenant,"Payments",null);ReflectionTestUtils.setField(managedService,"id",UUID.randomUUID());tickets=List.of(ticket("Card declined"),ticket("POS checkout fails"),ticket("Transactions refused"));source=tickets.get(0);when(ticketRepository.findForEmbeddingByIdAndTenant_Id(source.getId(),tenant.getId())).thenReturn(Optional.of(source));lenient().when(embeddingRepository.findByTenantIdAndTicketId(tenant.getId(),source.getId())).thenReturn(Optional.empty());lenient().when(embeddingProvider.modelName()).thenReturn("nomic");lenient().when(embeddingProvider.generateEmbedding(anyString())).thenReturn(vector());}

    @Test void createsSuggestionForThreeRelatedActiveTickets(){when(embeddingRepository.findSimilarActive(eq(tenant.getId()),eq(source.getId()),anyString(),eq("nomic"),any(),eq(.80d),eq(20))).thenReturn(List.of(match(tickets.get(1),.91),match(tickets.get(2),.86)));when(incidentRepository.findActiveContainingAny(eq(tenant.getId()),anyCollection())).thenReturn(List.of());when(incidentRepository.save(any())).thenAnswer(inv->{Incident incident=inv.getArgument(0);ReflectionTestUtils.setField(incident,"id",UUID.randomUUID());return incident;});when(ticketRepository.findByTenantIdAndIdIn(eq(tenant.getId()),anyList())).thenReturn(tickets);when(incidentTicketRepository.countByTenantIdAndIncidentId(any(),any())).thenReturn(3L);
        service.process(tenant.getId(),source.getId());
        verify(incidentRepository).lockTenant(tenant.getId());verify(incidentRepository).save(any(Incident.class));verify(incidentTicketRepository,times(3)).save(any(IncidentTicket.class));verify(historyRepository,atLeast(4)).save(any(IncidentHistory.class));}

    @Test void doesNotCreateWhenMinimumGroupIsNotReached(){when(embeddingRepository.findSimilarActive(any(),any(),anyString(),anyString(),any(),anyDouble(),anyInt())).thenReturn(List.of(match(tickets.get(1),.91)));service.process(tenant.getId(),source.getId());verify(incidentRepository).lockTenant(tenant.getId());verify(incidentRepository,never()).save(any());}

    @Test void duplicateEventDoesNotDuplicateIncidentOrLinks(){when(embeddingRepository.findSimilarActive(any(),any(),anyString(),anyString(),any(),anyDouble(),anyInt())).thenReturn(List.of(match(tickets.get(1),.91),match(tickets.get(2),.86)));Incident existing=new Incident(tenant,managedService,"Existing","Description","Rules");ReflectionTestUtils.setField(existing,"id",UUID.randomUUID());when(incidentRepository.findActiveContainingAny(eq(tenant.getId()),anyCollection())).thenReturn(List.of(existing));when(ticketRepository.findByTenantIdAndIdIn(eq(tenant.getId()),anyList())).thenReturn(tickets);when(incidentTicketRepository.existsByTenantIdAndIncidentIdAndTicketId(eq(tenant.getId()),eq(existing.getId()),any())).thenReturn(true);when(incidentTicketRepository.countByTenantIdAndIncidentId(any(),any())).thenReturn(3L);service.process(tenant.getId(),source.getId());verify(incidentRepository,never()).save(any());verify(incidentTicketRepository,never()).save(any());}

    @Test void acquiresTenantLockBeforeCheckingExistingGroups(){when(embeddingRepository.findSimilarActive(any(),any(),anyString(),anyString(),any(),anyDouble(),anyInt())).thenReturn(List.of(match(tickets.get(1),.91),match(tickets.get(2),.86)));Incident confirmed=new Incident(tenant,managedService,"Confirmed","Description","Rules");ReflectionTestUtils.setField(confirmed,"id",UUID.randomUUID());User manager=user();confirmed.confirm(manager);when(incidentRepository.findActiveContainingAny(eq(tenant.getId()),anyCollection())).thenReturn(List.of(confirmed));service.process(tenant.getId(),source.getId());InOrder order=inOrder(incidentRepository);order.verify(incidentRepository).lockTenant(tenant.getId());order.verify(incidentRepository).findActiveContainingAny(eq(tenant.getId()),anyCollection());verify(incidentTicketRepository,never()).save(any());}

    @Test void ollamaFailureIsPropagatedForRabbitRetryAndDoesNotAffectTicket(){when(embeddingProvider.generateEmbedding(anyString())).thenThrow(new AiProviderTransientException("offline",new RuntimeException()));assertThrows(AiProviderTransientException.class,()->service.process(tenant.getId(),source.getId()));verify(incidentRepository,never()).save(any());verify(embeddingRepository,never()).save(any());}

    @Test void terminalTicketIsRemovedOnlyFromAutomaticSuggestions(){source.cancel();TicketActiveEmbedding embedding=mock(TicketActiveEmbedding.class);when(embeddingRepository.findByTenantIdAndTicketId(tenant.getId(),source.getId())).thenReturn(Optional.of(embedding));Incident suggestion=new Incident(tenant,managedService,"Suggestion","Description","Rules");ReflectionTestUtils.setField(suggestion,"id",UUID.randomUUID());IncidentTicket link=new IncidentTicket(suggestion,source,IncidentAssociationSource.AUTOMATIC,.9);when(incidentTicketRepository.findAllByTenantIdAndTicketIdOrderByAssociatedAtDesc(tenant.getId(),source.getId())).thenReturn(List.of(link));when(incidentRepository.findByIdAndTenantId(suggestion.getId(),tenant.getId())).thenReturn(Optional.of(suggestion));service.process(tenant.getId(),source.getId());verify(embeddingRepository).delete(embedding);verify(incidentTicketRepository).delete(link);verify(embeddingProvider,never()).generateEmbedding(anyString());}

    private Ticket ticket(String title){User requester=user();Ticket ticket=new Ticket(requester,title,"Payment operation unavailable",TicketType.INCIDENT,TicketPriority.HIGH);ReflectionTestUtils.setField(ticket,"id",UUID.randomUUID());ticket.relateTo(managedService);return ticket;}
    private User user(){User user=new User(tenant,"User","u"+UUID.randomUUID()+"@acme.test","hash",UserStatus.ACTIVE);ReflectionTestUtils.setField(user,"id",UUID.randomUUID());return user;}
    private List<Double> vector(){List<Double> values=new ArrayList<>(Collections.nCopies(768,0d));values.set(0,1d);return values;}
    private ActiveSimilarTicketProjection match(Ticket ticket,double similarity){return new ActiveSimilarTicketProjection(){public UUID getTicketId(){return ticket.getId();}public UUID getServiceId(){return managedService.getId();}public String getTitle(){return ticket.getTitle();}public Double getSimilarity(){return similarity;}public Instant getCreatedAt(){return Instant.now();}};}
}
