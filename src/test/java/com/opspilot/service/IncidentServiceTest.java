package com.opspilot.service;

import com.opspilot.enums.*;
import com.opspilot.model.*;
import com.opspilot.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class IncidentServiceTest {
 @Mock IncidentRepository incidentRepository; @Mock IncidentTicketRepository linkRepository; @Mock IncidentHistoryRepository historyRepository; @Mock TicketRepository ticketRepository; @Mock UserRepository userRepository; @Mock IncidentRealtimeService realtimeService;
 IncidentService service; Tenant tenant; ManagedService managedService; User manager; Ticket ticket; Incident incident;
 @BeforeEach void setup(){service=new IncidentService(incidentRepository,linkRepository,historyRepository,ticketRepository,userRepository,realtimeService);tenant=new Tenant("Acme","acme-service-test");ReflectionTestUtils.setField(tenant,"id",UUID.randomUUID());managedService=new ManagedService(tenant,"Payments",null);ReflectionTestUtils.setField(managedService,"id",UUID.randomUUID());manager=new User(tenant,"Manager","manager@acme.test","hash",UserStatus.ACTIVE);ReflectionTestUtils.setField(manager,"id",UUID.randomUUID());ticket=new Ticket(manager,"Failure","Description",TicketType.INCIDENT,TicketPriority.HIGH);ReflectionTestUtils.setField(ticket,"id",UUID.randomUUID());ticket.relateTo(managedService);incident=new Incident(tenant,managedService,"Outage","Description","Rules");ReflectionTestUtils.setField(incident,"id",UUID.randomUUID());lenient().when(linkRepository.findAllByTenantIdAndIncidentIdOrderByAssociatedAtAsc(any(),any())).thenReturn(List.of());}
 @Test void confirmsAndAuditsSuggestion(){stubIncident();service.confirm(incident.getId(),tenant.getId(),manager.getId());assertEquals(IncidentStatus.CONFIRMED,incident.getStatus());verify(historyRepository).save(argThat(h->h.getAction().equals("INCIDENT_CONFIRMED")));verify(realtimeService).publishAfterCommit(tenant.getId(),incident.getId(),IncidentStatus.CONFIRMED);}
 @Test void rejectsAndAuditsSuggestion(){stubIncident();service.reject(incident.getId(),tenant.getId(),manager.getId());assertEquals(IncidentStatus.REJECTED,incident.getStatus());verify(historyRepository).save(argThat(h->h.getAction().equals("INCIDENT_REJECTED")));}
 @Test void addsAndRemovesTicketWithManualAudit(){stubIncident();when(ticketRepository.findByIdAndTenantId(ticket.getId(),tenant.getId())).thenReturn(Optional.of(ticket));when(linkRepository.existsByTenantIdAndIncidentIdAndTicketId(tenant.getId(),incident.getId(),ticket.getId())).thenReturn(false);service.addTicket(incident.getId(),tenant.getId(),manager.getId(),ticket.getId());verify(linkRepository).save(argThat(link->link.getAssociationSource()==IncidentAssociationSource.MANUAL));verify(historyRepository).save(argThat(h->h.getAction().equals("TICKET_ASSOCIATED")));IncidentTicket link=new IncidentTicket(incident,ticket,IncidentAssociationSource.MANUAL,null);when(linkRepository.findByTenantIdAndIncidentIdAndTicketId(tenant.getId(),incident.getId(),ticket.getId())).thenReturn(Optional.of(link));service.removeTicket(incident.getId(),tenant.getId(),manager.getId(),ticket.getId());verify(linkRepository).delete(link);verify(historyRepository).save(argThat(h->h.getAction().equals("TICKET_REMOVED")));}
 @Test void appliesPaginationFiltersAndPreservesRepositoryOrder(){PageRequest pageable=PageRequest.of(1,10);when(incidentRepository.findPageIds(tenant.getId(),manager.getId(),true,"SUGGESTED","HIGH","pay","severity-desc",pageable)).thenReturn(new PageImpl<>(List.of(incident.getId()),pageable,11));when(incidentRepository.findByTenantIdAndIdIn(tenant.getId(),List.of(incident.getId()))).thenReturn(List.of(incident));var result=service.findPage(tenant.getId(),manager.getId(),true,IncidentStatus.SUGGESTED,IncidentSeverity.HIGH," Pay ","severity-desc",pageable);assertEquals(11,result.getTotalElements());assertEquals(incident.getId(),result.getContent().get(0).id());}
 @Test void agentReceivesOnlyAccessibleRelatedTickets(){stubIncident();Ticket hidden=new Ticket(manager,"Hidden failure","Description",TicketType.INCIDENT,TicketPriority.HIGH);ReflectionTestUtils.setField(hidden,"id",UUID.randomUUID());hidden.relateTo(managedService);IncidentTicket visibleLink=new IncidentTicket(incident,ticket,IncidentAssociationSource.AUTOMATIC,.91);IncidentTicket hiddenLink=new IncidentTicket(incident,hidden,IncidentAssociationSource.AUTOMATIC,.89);when(linkRepository.findAllByTenantIdAndIncidentIdOrderByAssociatedAtAsc(tenant.getId(),incident.getId())).thenReturn(List.of(visibleLink,hiddenLink));when(ticketRepository.findAgentAccessibleById(ticket.getId(),tenant.getId(),manager.getId())).thenReturn(Optional.of(ticket));when(ticketRepository.findAgentAccessibleById(hidden.getId(),tenant.getId(),manager.getId())).thenReturn(Optional.empty());var response=service.find(incident.getId(),tenant.getId(),manager.getId(),false);assertEquals(1,response.ticketCount());assertEquals(ticket.getId(),response.tickets().getFirst().ticketId());}
 @Test void returnsChronologicalHistory(){stubIncident();IncidentHistory first=IncidentHistory.create(incident,null,"INCIDENT_SUGGESTED",null,null,null);ReflectionTestUtils.setField(first,"id",UUID.randomUUID());when(historyRepository.findAllByTenantIdAndIncidentIdOrderByCreatedAtAsc(tenant.getId(),incident.getId())).thenReturn(List.of(first));var result=service.history(incident.getId(),tenant.getId(),manager.getId(),true);assertEquals("INCIDENT_SUGGESTED",result.get(0).action());}
 private void stubIncident(){when(incidentRepository.findByIdAndTenantId(incident.getId(),tenant.getId())).thenReturn(Optional.of(incident));lenient().when(userRepository.findByIdAndTenantId(manager.getId(),tenant.getId())).thenReturn(Optional.of(manager));}
}
