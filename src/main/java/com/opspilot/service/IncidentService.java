package com.opspilot.service;

import com.opspilot.dto.response.*;
import com.opspilot.enums.*;
import com.opspilot.exception.*;
import com.opspilot.model.*;
import com.opspilot.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.beans.factory.annotation.Autowired;
import com.opspilot.messaging.event.NotificationRequestedEvent;
import com.opspilot.messaging.event.IncidentConfirmedEvent;
import com.opspilot.enums.NotificationEventType;
import org.springframework.data.domain.*;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class IncidentService {
    private final IncidentRepository incidentRepository;
    private final IncidentTicketRepository incidentTicketRepository;
    private final IncidentHistoryRepository historyRepository;
    private final TicketRepository ticketRepository;
    private final UserRepository userRepository;
    private final IncidentRealtimeService realtimeService;
    private final ApplicationEventPublisher eventPublisher;

    @Autowired public IncidentService(IncidentRepository a,IncidentTicketRepository b,IncidentHistoryRepository c,TicketRepository d,UserRepository e,IncidentRealtimeService f,ApplicationEventPublisher publisher){incidentRepository=a;incidentTicketRepository=b;historyRepository=c;ticketRepository=d;userRepository=e;realtimeService=f;eventPublisher=publisher;}
    public IncidentService(IncidentRepository a,IncidentTicketRepository b,IncidentHistoryRepository c,TicketRepository d,UserRepository e,IncidentRealtimeService f){this(a,b,c,d,e,f,null);}

    @Transactional(readOnly=true)
    public Page<IncidentResponse> findPage(UUID tenantId, UUID userId, boolean privileged, IncidentStatus status,
            IncidentSeverity severity, String search, String sort, Pageable pageable) {
        Page<UUID> ids=incidentRepository.findPageIds(tenantId,userId,privileged,status==null?null:status.name(),
                severity==null?null:severity.name(),normalize(search),sort,pageable);
        Map<UUID,Incident> incidents=incidentRepository.findByTenantIdAndIdIn(tenantId,ids.getContent()).stream()
                .collect(Collectors.toMap(Incident::getId, Function.identity()));
        List<IncidentResponse> content=ids.getContent().stream().map(incidents::get)
                .map(incident -> toResponse(incident, userId, privileged)).toList();
        return new PageImpl<>(content,pageable,ids.getTotalElements());
    }

    @Transactional(readOnly=true)
    public IncidentSummaryResponse summary(UUID tenantId, UUID userId, boolean privileged) {
        List<Incident> visible=incidentRepository.findByTenantIdAndIdIn(tenantId,
                incidentRepository.findPageIds(tenantId,userId,privileged,null,null,"","created-desc",Pageable.unpaged()).getContent());
        return new IncidentSummaryResponse(visible.stream().filter(i->i.getStatus()==IncidentStatus.SUGGESTED).count(),
                visible.stream().filter(i->i.getStatus()==IncidentStatus.CONFIRMED||i.getStatus()==IncidentStatus.INVESTIGATING).count(),
                visible.stream().filter(i->i.getStatus()==IncidentStatus.RESOLVED).count());
    }

    @Transactional(readOnly=true)
    public IncidentResponse find(UUID id, UUID tenantId, UUID userId, boolean privileged) {
        Incident incident=get(id,tenantId); assertVisible(incident,userId,privileged);
        return toResponse(incident,userId,privileged);
    }

    @Transactional(readOnly=true)
    public List<IncidentResponse> findByTicket(UUID ticketId, UUID tenantId, UUID userId, boolean privileged) {
        Ticket ticket=ticketRepository.findByIdAndTenantId(ticketId,tenantId).orElseThrow(TicketNotFoundException::new);
        if(!privileged && ticketRepository.findAgentAccessibleById(ticketId,tenantId,userId).isEmpty()) throw new AccessDeniedException("Ticket is not accessible");
        return incidentTicketRepository.findAllByTenantIdAndTicketIdOrderByAssociatedAtDesc(tenantId,ticketId).stream()
                .map(link->get(link.getIncidentId(),tenantId)).filter(i->i.getStatus()!=IncidentStatus.REJECTED)
                .map(incident -> toResponse(incident,userId,privileged)).toList();
    }

    @Transactional public IncidentResponse confirm(UUID id,UUID tenantId,UUID actorId){Incident i=get(id,tenantId); User u=user(actorId,tenantId); IncidentStatus old=i.getStatus(); i.confirm(u); history(i,u,"INCIDENT_CONFIRMED","status",old.name(),i.getStatus().name());notify(i,NotificationEventType.INCIDENT_CONFIRMED,"Incidente confirmado");if(eventPublisher!=null)eventPublisher.publishEvent(new IncidentConfirmedEvent(tenantId,id));changed(i); return toResponse(i);}
    @Transactional public IncidentResponse reject(UUID id,UUID tenantId,UUID actorId){Incident i=get(id,tenantId); User u=user(actorId,tenantId); IncidentStatus old=i.getStatus(); i.reject(); history(i,u,"INCIDENT_REJECTED","status",old.name(),i.getStatus().name());changed(i); return toResponse(i);}
    @Transactional public IncidentResponse changeStatus(UUID id,UUID tenantId,UUID actorId,IncidentStatus status){Incident i=get(id,tenantId); IncidentStatus old=i.getStatus(); if(old==status)return toResponse(i); User u=user(actorId,tenantId); i.transitionTo(status);if(status==IncidentStatus.RESOLVED)i.stopEscalation(); history(i,u,status==IncidentStatus.RESOLVED?"INCIDENT_RESOLVED":"STATUS_CHANGED","status",old.name(),status.name());if(status==IncidentStatus.RESOLVED)notify(i,NotificationEventType.INCIDENT_RESOLVED,"Incidente resolvido");changed(i); return toResponse(i);}
    @Transactional public IncidentResponse changeSeverity(UUID id,UUID tenantId,UUID actorId,IncidentSeverity severity){Incident i=get(id,tenantId); IncidentSeverity old=i.getSeverity(); if(old==severity)return toResponse(i); User u=user(actorId,tenantId); i.changeSeverity(severity); history(i,u,"SEVERITY_CHANGED","severity",old.name(),severity.name());changed(i); return toResponse(i);}
    @Transactional public IncidentResponse addTicket(UUID id,UUID tenantId,UUID actorId,UUID ticketId){Incident i=get(id,tenantId); User u=user(actorId,tenantId); Ticket t=ticketRepository.findByIdAndTenantId(ticketId,tenantId).orElseThrow(TicketNotFoundException::new); if(!incidentTicketRepository.existsByTenantIdAndIncidentIdAndTicketId(tenantId,id,ticketId)){incidentTicketRepository.save(new IncidentTicket(i,t,IncidentAssociationSource.MANUAL,null));history(i,u,"TICKET_ASSOCIATED","ticketId",null,ticketId.toString());changed(i);}return toResponse(i);}
    @Transactional public IncidentResponse removeTicket(UUID id,UUID tenantId,UUID actorId,UUID ticketId){Incident i=get(id,tenantId);User u=user(actorId,tenantId);IncidentTicket link=incidentTicketRepository.findByTenantIdAndIncidentIdAndTicketId(tenantId,id,ticketId).orElseThrow(TicketNotFoundException::new);incidentTicketRepository.delete(link);history(i,u,"TICKET_REMOVED","ticketId",ticketId.toString(),null);changed(i);return toResponse(i);}
    @Transactional(readOnly=true) public List<IncidentHistoryResponse> history(UUID id,UUID tenantId,UUID userId,boolean privileged){Incident i=get(id,tenantId);assertVisible(i,userId,privileged);return historyRepository.findAllByTenantIdAndIncidentIdOrderByCreatedAtAsc(tenantId,id).stream().map(h->new IncidentHistoryResponse(h.getId(),h.getAction(),h.getFieldName(),h.getOldValue(),h.getNewValue(),h.getUserId(),h.getCreatedAt())).toList();}

    private IncidentResponse toResponse(Incident incident){return toResponse(incident,null,true);}
    private IncidentResponse toResponse(Incident incident,UUID userId,boolean privileged){List<IncidentTicketResponse> tickets=incidentTicketRepository.findAllByTenantIdAndIncidentIdOrderByAssociatedAtAsc(incident.getTenant().getId(),incident.getId()).stream().filter(link->privileged||ticketRepository.findAgentAccessibleById(link.getTicketId(),incident.getTenant().getId(),userId).isPresent()).map(link->{Ticket t=link.getTicket();return new IncidentTicketResponse(t.getId(),t.getTitle(),t.getPriority(),t.getStatus(),t.getService()==null?null:t.getService().getId(),t.getService()==null?null:t.getService().getName(),link.getAssociationSource(),link.getSimilarityScore(),t.getCreatedAt(),link.getAssociatedAt());}).toList();return new IncidentResponse(incident.getId(),"INC-"+incident.getId().toString().substring(0,8).toUpperCase(Locale.ROOT),incident.getTitle(),incident.getDescription(),incident.getStatus(),incident.getSeverity(),incident.getService()==null?null:incident.getService().getId(),incident.getService()==null?null:incident.getService().getName(),incident.getCorrelationExplanation(),tickets.size(),tickets,incident.getCreatedAt(),incident.getUpdatedAt(),incident.getConfirmedAt(),incident.getResolvedAt(),incident.getConfirmedBy()==null?null:incident.getConfirmedBy().getId(),incident.getConfirmedBy()==null?null:incident.getConfirmedBy().getName());}
    private Incident get(UUID id,UUID tenantId){return incidentRepository.findByIdAndTenantId(id,tenantId).orElseThrow(IncidentNotFoundException::new);}
    private User user(UUID id,UUID tenantId){return userRepository.findByIdAndTenantId(id,tenantId).orElseThrow(UserNotFoundException::new);}
    private void history(Incident i,User u,String action,String field,String oldValue,String newValue){historyRepository.save(IncidentHistory.create(i,u,action,field,oldValue,newValue));}
    private void assertVisible(Incident i,UUID userId,boolean privileged){if(privileged)return;boolean visible=incidentTicketRepository.findAllByTenantIdAndIncidentIdOrderByAssociatedAtAsc(i.getTenant().getId(),i.getId()).stream().anyMatch(link->ticketRepository.findAgentAccessibleById(link.getTicketId(),i.getTenant().getId(),userId).isPresent());if(!visible)throw new AccessDeniedException("Incident is not accessible");}
    private String normalize(String value){return value==null?"":value.trim().toLowerCase(Locale.ROOT);}
    private void changed(Incident incident){realtimeService.publishAfterCommit(incident.getTenant().getId(),incident.getId(),incident.getStatus());}
    private void notify(Incident i,NotificationEventType type,String title){if(eventPublisher==null)return;UUID manager=userRepository.findSlaEscalationManager(i.getTenant().getId()).map(User::getId).orElse(null);eventPublisher.publishEvent(NotificationRequestedEvent.incident(i.getTenant().getId(),type,i.getId(),title,"O incidente '"+i.getTitle()+"' foi atualizado.",manager==null?List.of():List.of(manager)));}
}
