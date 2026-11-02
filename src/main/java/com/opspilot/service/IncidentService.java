package com.opspilot.service;

import com.opspilot.dto.response.*;
import com.opspilot.enums.*;
import com.opspilot.exception.*;
import com.opspilot.model.*;
import com.opspilot.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.*;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service @RequiredArgsConstructor
public class IncidentService {
    private final IncidentRepository incidentRepository;
    private final IncidentTicketRepository incidentTicketRepository;
    private final IncidentHistoryRepository historyRepository;
    private final TicketRepository ticketRepository;
    private final UserRepository userRepository;
    private final IncidentRealtimeService realtimeService;

    @Transactional(readOnly=true)
    public Page<IncidentResponse> findPage(UUID tenantId, UUID userId, boolean privileged, IncidentStatus status,
            IncidentSeverity severity, String search, String sort, Pageable pageable) {
        Page<UUID> ids=incidentRepository.findPageIds(tenantId,userId,privileged,status==null?null:status.name(),
                severity==null?null:severity.name(),normalize(search),sort,pageable);
        if(ids.isEmpty()) return new PageImpl<>(List.of(),pageable,ids.getTotalElements());
        Map<UUID,Incident> incidents=incidentRepository.findByTenantIdAndIdIn(tenantId,ids.getContent()).stream()
                .collect(Collectors.toMap(Incident::getId, Function.identity()));
        Map<UUID,List<IncidentTicketView>> tickets=responseLinks(tenantId,ids.getContent(),userId,privileged);
        List<IncidentResponse> content=ids.getContent().stream().map(incidents::get)
                .map(incident -> toResponse(incident,tickets.getOrDefault(incident.getId(),List.of()))).toList();
        return new PageImpl<>(content,pageable,ids.getTotalElements());
    }

    @Transactional(readOnly=true)
    public IncidentSummaryResponse summary(UUID tenantId, UUID userId, boolean privileged) {
        IncidentSummaryProjection result=incidentRepository.summarizeVisible(tenantId,userId,privileged);
        return new IncidentSummaryResponse(result.getSuggested(),result.getActive(),result.getResolved());
    }

    @Transactional(readOnly=true)
    public IncidentResponse find(UUID id, UUID tenantId, UUID userId, boolean privileged) {
        Incident incident=get(id,tenantId);
        List<IncidentTicketView> links=responseLinks(tenantId,List.of(id),userId,privileged).getOrDefault(id,List.of());
        if(!privileged&&links.isEmpty()) throw new AccessDeniedException("Incident is not accessible");
        return toResponse(incident,links);
    }

    @Transactional(readOnly=true)
    public List<IncidentResponse> findByTicket(UUID ticketId, UUID tenantId, UUID userId, boolean privileged) {
        Ticket ticket=ticketRepository.findByIdAndTenantId(ticketId,tenantId).orElseThrow(TicketNotFoundException::new);
        if(!privileged && ticketRepository.findAgentAccessibleById(ticketId,tenantId,userId).isEmpty()) throw new AccessDeniedException("Ticket is not accessible");
        List<UUID> incidentIds=incidentTicketRepository.findAllByTenantIdAndTicketIdOrderByAssociatedAtDesc(tenantId,ticketId)
                .stream().map(IncidentTicket::getIncidentId).distinct().toList();
        if(incidentIds.isEmpty()) return List.of();
        Map<UUID,Incident> incidents=incidentRepository.findByTenantIdAndIdIn(tenantId,incidentIds).stream()
                .collect(Collectors.toMap(Incident::getId,Function.identity()));
        List<Incident> visible=incidentIds.stream().map(incidents::get).filter(Objects::nonNull)
                .filter(i->i.getStatus()!=IncidentStatus.REJECTED).toList();
        Map<UUID,List<IncidentTicketView>> links=responseLinks(tenantId,visible.stream().map(Incident::getId).toList(),userId,privileged);
        return visible.stream().map(i->toResponse(i,links.getOrDefault(i.getId(),List.of()))).toList();
    }

    @Transactional public IncidentResponse confirm(UUID id,UUID tenantId,UUID actorId){Incident i=get(id,tenantId); User u=user(actorId,tenantId); IncidentStatus old=i.getStatus(); i.confirm(u); history(i,u,"INCIDENT_CONFIRMED","status",old.name(),i.getStatus().name());changed(i); return toResponse(i);}
    @Transactional public IncidentResponse reject(UUID id,UUID tenantId,UUID actorId){Incident i=get(id,tenantId); User u=user(actorId,tenantId); IncidentStatus old=i.getStatus(); i.reject(); history(i,u,"INCIDENT_REJECTED","status",old.name(),i.getStatus().name());changed(i); return toResponse(i);}
    @Transactional public IncidentResponse changeStatus(UUID id,UUID tenantId,UUID actorId,IncidentStatus status){Incident i=get(id,tenantId); IncidentStatus old=i.getStatus(); if(old==status)return toResponse(i); User u=user(actorId,tenantId); i.transitionTo(status); history(i,u,status==IncidentStatus.RESOLVED?"INCIDENT_RESOLVED":"STATUS_CHANGED","status",old.name(),status.name());changed(i); return toResponse(i);}
    @Transactional public IncidentResponse changeSeverity(UUID id,UUID tenantId,UUID actorId,IncidentSeverity severity){Incident i=get(id,tenantId); IncidentSeverity old=i.getSeverity(); if(old==severity)return toResponse(i); User u=user(actorId,tenantId); i.changeSeverity(severity); history(i,u,"SEVERITY_CHANGED","severity",old.name(),severity.name());changed(i); return toResponse(i);}
    @Transactional public IncidentResponse addTicket(UUID id,UUID tenantId,UUID actorId,UUID ticketId){Incident i=get(id,tenantId); User u=user(actorId,tenantId); Ticket t=ticketRepository.findByIdAndTenantId(ticketId,tenantId).orElseThrow(TicketNotFoundException::new); if(!incidentTicketRepository.existsByTenantIdAndIncidentIdAndTicketId(tenantId,id,ticketId)){incidentTicketRepository.save(new IncidentTicket(i,t,IncidentAssociationSource.MANUAL,null));history(i,u,"TICKET_ASSOCIATED","ticketId",null,ticketId.toString());changed(i);}return toResponse(i);}
    @Transactional public IncidentResponse removeTicket(UUID id,UUID tenantId,UUID actorId,UUID ticketId){Incident i=get(id,tenantId);User u=user(actorId,tenantId);IncidentTicket link=incidentTicketRepository.findByTenantIdAndIncidentIdAndTicketId(tenantId,id,ticketId).orElseThrow(TicketNotFoundException::new);incidentTicketRepository.delete(link);history(i,u,"TICKET_REMOVED","ticketId",ticketId.toString(),null);changed(i);return toResponse(i);}
    @Transactional(readOnly=true) public List<IncidentHistoryResponse> history(UUID id,UUID tenantId,UUID userId,boolean privileged){Incident i=get(id,tenantId);assertVisible(i,userId,privileged);return historyRepository.findAllByTenantIdAndIncidentIdOrderByCreatedAtAsc(tenantId,id).stream().map(h->new IncidentHistoryResponse(h.getId(),h.getAction(),h.getFieldName(),h.getOldValue(),h.getNewValue(),h.getUserId(),h.getCreatedAt())).toList();}

    private IncidentResponse toResponse(Incident incident){return toResponse(incident,responseLinks(incident.getTenant().getId(),List.of(incident.getId()),null,true).getOrDefault(incident.getId(),List.of()));}
    private IncidentResponse toResponse(Incident incident,List<IncidentTicketView> links){List<IncidentTicketResponse> tickets=links.stream().map(link->new IncidentTicketResponse(link.ticketId(),link.title(),link.priority(),link.status(),link.serviceId(),link.serviceName(),link.associationSource(),link.similarityScore(),link.ticketCreatedAt(),link.associatedAt())).toList();return new IncidentResponse(incident.getId(),"INC-"+incident.getId().toString().substring(0,8).toUpperCase(Locale.ROOT),incident.getTitle(),incident.getDescription(),incident.getStatus(),incident.getSeverity(),incident.getService()==null?null:incident.getService().getId(),incident.getService()==null?null:incident.getService().getName(),incident.getCorrelationExplanation(),tickets.size(),tickets,incident.getCreatedAt(),incident.getUpdatedAt(),incident.getConfirmedAt(),incident.getResolvedAt(),incident.getConfirmedBy()==null?null:incident.getConfirmedBy().getId(),incident.getConfirmedBy()==null?null:incident.getConfirmedBy().getName());}
    private Map<UUID,List<IncidentTicketView>> responseLinks(UUID tenantId,Collection<UUID> incidentIds,UUID userId,boolean privileged){if(incidentIds.isEmpty())return Map.of();return incidentTicketRepository.findResponseLinks(tenantId,incidentIds,userId,privileged).stream().collect(Collectors.groupingBy(IncidentTicketView::incidentId,LinkedHashMap::new,Collectors.toList()));}
    private Incident get(UUID id,UUID tenantId){return incidentRepository.findByIdAndTenantId(id,tenantId).orElseThrow(IncidentNotFoundException::new);}
    private User user(UUID id,UUID tenantId){return userRepository.findByIdAndTenantId(id,tenantId).orElseThrow(UserNotFoundException::new);}
    private void history(Incident i,User u,String action,String field,String oldValue,String newValue){historyRepository.save(IncidentHistory.create(i,u,action,field,oldValue,newValue));}
    private void assertVisible(Incident i,UUID userId,boolean privileged){if(!privileged&&!incidentTicketRepository.existsAccessibleByIncidentId(i.getTenant().getId(),i.getId(),userId))throw new AccessDeniedException("Incident is not accessible");}
    private String normalize(String value){return value==null?"":value.trim().toLowerCase(Locale.ROOT);}
    private void changed(Incident incident){realtimeService.publishAfterCommit(incident.getTenant().getId(),incident.getId(),incident.getStatus());}
}
