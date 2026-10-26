package com.opspilot.service;

import com.opspilot.ai.OllamaEmbeddingProvider;
import com.opspilot.enums.IncidentAssociationSource;
import com.opspilot.enums.IncidentStatus;
import com.opspilot.enums.TicketStatus;
import com.opspilot.model.*;
import com.opspilot.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.beans.factory.annotation.Autowired;
import com.opspilot.enums.NotificationEventType;
import com.opspilot.messaging.event.NotificationRequestedEvent;
import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.*;

@Service
public class IncidentCorrelationService {
    private final TicketRepository ticketRepository;
    private final TicketActiveEmbeddingRepository embeddingRepository;
    private final IncidentRepository incidentRepository;
    private final IncidentTicketRepository incidentTicketRepository;
    private final IncidentHistoryRepository historyRepository;
    private final OllamaEmbeddingProvider embeddingProvider;
    private final IncidentRealtimeService realtimeService;
    private final ApplicationEventPublisher eventPublisher;

    @Autowired public IncidentCorrelationService(TicketRepository a,TicketActiveEmbeddingRepository b,IncidentRepository c,IncidentTicketRepository d,IncidentHistoryRepository e,OllamaEmbeddingProvider f,IncidentRealtimeService g,ApplicationEventPublisher publisher){ticketRepository=a;embeddingRepository=b;incidentRepository=c;incidentTicketRepository=d;historyRepository=e;embeddingProvider=f;realtimeService=g;eventPublisher=publisher;}
    public IncidentCorrelationService(TicketRepository a,TicketActiveEmbeddingRepository b,IncidentRepository c,IncidentTicketRepository d,IncidentHistoryRepository e,OllamaEmbeddingProvider f,IncidentRealtimeService g){this(a,b,c,d,e,f,g,null);}

    @Value("${app.incidents.correlation.min-similarity:0.80}") private double minSimilarity;
    @Value("${app.incidents.correlation.minimum-tickets:3}") private int minimumTickets;
    @Value("${app.incidents.correlation.window-hours:24}") private long windowHours;
    @Value("${app.incidents.correlation.max-candidates:20}") private int maxCandidates;
    @Value("${app.incidents.correlation.require-same-service:true}") private boolean requireSameService;

    @PostConstruct
    void validateConfiguration() {
        if (!Double.isFinite(minSimilarity) || minSimilarity < 0 || minSimilarity > 1)
            throw new IllegalArgumentException("Incident minimum similarity must be between 0 and 1");
        if (minimumTickets < 2) throw new IllegalArgumentException("Incident minimum tickets must be at least 2");
        if (windowHours < 1) throw new IllegalArgumentException("Incident window must be positive");
        if (maxCandidates < minimumTickets - 1) throw new IllegalArgumentException("Incident max candidates is too small");
    }

    /** Idempotently indexes an active ticket and applies deterministic grouping rules. */
    @Transactional
    public void process(UUID tenantId, UUID ticketId) {
        Ticket ticket = ticketRepository.findForEmbeddingByIdAndTenant_Id(ticketId, tenantId)
                .orElseThrow(() -> new IllegalArgumentException("Ticket not found"));
        // Serializes correlation decisions inside one tenant. Different tenants remain fully parallel.
        incidentRepository.lockTenant(tenantId);
        if (!isActive(ticket.getStatus())) {
            embeddingRepository.findByTenantIdAndTicketId(tenantId, ticketId).ifPresent(embeddingRepository::delete);
            detachFromSuggestions(tenantId, ticketId);
            return;
        }

        String content = "Ticket: %s\nServiço: %s\nDescrição:\n%s".formatted(ticket.getTitle(),
                ticket.getService() == null ? "Não informado" : ticket.getService().getName(), ticket.getDescription());
        String hash = sha256(content);
        String model = embeddingProvider.modelName();
        TicketActiveEmbedding stored = embeddingRepository.findByTenantIdAndTicketId(tenantId, ticketId).orElse(null);
        float[] vector;
        if (stored != null && stored.getContentHash().equals(hash) && stored.getEmbeddingModel().equals(model)) {
            vector = stored.getEmbedding();
        } else {
            vector = toVector(embeddingProvider.generateEmbedding(content));
            if (stored == null) stored = new TicketActiveEmbedding(ticket, vector, model, hash);
            else stored.update(vector, model, hash);
            embeddingRepository.save(stored);
        }

        List<ActiveSimilarTicketProjection> matches = embeddingRepository.findSimilarActive(tenantId, ticketId,
                toPgVector(vector), model, Instant.now().minus(Duration.ofHours(windowHours)), minSimilarity, maxCandidates);
        UUID serviceId = ticket.getService() == null ? null : ticket.getService().getId();
        List<ActiveSimilarTicketProjection> eligible = matches.stream()
                .filter(candidate -> !requireSameService || Objects.equals(serviceId, candidate.getServiceId()))
                .toList();
        if (eligible.size() + 1 < minimumTickets) {
            detachFromSuggestions(tenantId, ticketId);
            return;
        }

        LinkedHashSet<UUID> groupIds = new LinkedHashSet<>(); groupIds.add(ticketId);
        eligible.forEach(item -> groupIds.add(item.getTicketId()));
        List<Incident> overlapping = incidentRepository.findActiveContainingAny(tenantId, groupIds);
        Optional<Incident> suggestion = overlapping.stream().filter(i -> i.getStatus() == IncidentStatus.SUGGESTED).findFirst();
        if (suggestion.isEmpty() && !overlapping.isEmpty()) return; // Never attach automatically to a human-confirmed incident.

        Incident incident = suggestion.orElseGet(() -> {
            String serviceName = ticket.getService() == null ? "serviço não identificado" : ticket.getService().getName();
            String explanation = explanation(eligible.size() + 1, serviceName);
            Incident created = incidentRepository.save(new Incident(ticket.getTenant(), ticket.getService(),
                    "Possível falha em " + serviceName,
                    "Foram detectados tickets ativos com descrições semanticamente próximas no mesmo intervalo operacional.", explanation));
            historyRepository.save(IncidentHistory.create(created, null, "INCIDENT_SUGGESTED", null, null, null));
            if(eventPublisher!=null)eventPublisher.publishEvent(NotificationRequestedEvent.incident(tenantId, NotificationEventType.INCIDENT_DETECTED, created.getId(), "Possível incidente detectado", "Tickets semelhantes indicam um possível incidente em " + serviceName + ".", List.of(ticket.getRequester().getId())));
            return created;
        });

        Map<UUID, Double> scores = new HashMap<>(); scores.put(ticketId, 1d);
        eligible.forEach(item -> scores.put(item.getTicketId(), item.getSimilarity()));
        for (Ticket member : ticketRepository.findByTenantIdAndIdIn(tenantId, List.copyOf(groupIds))) {
            if (!incidentTicketRepository.existsByTenantIdAndIncidentIdAndTicketId(tenantId, incident.getId(), member.getId())) {
                incidentTicketRepository.save(new IncidentTicket(incident, member, IncidentAssociationSource.AUTOMATIC, scores.get(member.getId())));
                historyRepository.save(IncidentHistory.create(incident, null, "TICKET_ASSOCIATED", "ticketId", null, member.getId().toString()));
            }
        }
        incident.refreshSuggestion("Foram detectados " + incidentTicketRepository.countByTenantIdAndIncidentId(tenantId, incident.getId())
                + " tickets ativos correlacionados por regras semânticas, temporais e de serviço.", explanation(eligible.size()+1,
                ticket.getService()==null?"serviço não identificado":ticket.getService().getName()));
        realtimeService.publishAfterCommit(tenantId, incident.getId(), incident.getStatus());
    }

    private String explanation(int count, String service) {
        return "%d tickets do serviço %s superaram o limiar de similaridade %.2f, foram abertos em até %d horas e permanecem ativos. O score é similaridade vetorial, não uma probabilidade nem uma causa raiz comprovada."
                .formatted(count, service, minSimilarity, windowHours);
    }
    private boolean isActive(TicketStatus status) { return status==TicketStatus.OPEN || status==TicketStatus.ASSIGNED || status==TicketStatus.IN_PROGRESS || status==TicketStatus.WAITING_FOR_CUSTOMER; }
    private void detachFromSuggestions(UUID tenantId, UUID ticketId) {
        for (IncidentTicket link : incidentTicketRepository.findAllByTenantIdAndTicketIdOrderByAssociatedAtDesc(tenantId, ticketId)) {
            if (link.getAssociationSource() != IncidentAssociationSource.AUTOMATIC) continue;
            Incident incident = incidentRepository.findByIdAndTenantId(link.getIncidentId(), tenantId).orElse(null);
            if (incident == null || incident.getStatus() != IncidentStatus.SUGGESTED) continue;
            incidentTicketRepository.delete(link);
            historyRepository.save(IncidentHistory.create(incident, null, "TICKET_REMOVED", "ticketId", ticketId.toString(), null));
            realtimeService.publishAfterCommit(tenantId, incident.getId(), incident.getStatus());
        }
    }
    private float[] toVector(List<Double> values) {
        if (values == null || values.size()!=768) throw new IllegalStateException("Embedding must contain 768 dimensions");
        float[] result=new float[768]; boolean nonZero=false;
        for(int i=0;i<768;i++){Double value=values.get(i); if(value==null||!Double.isFinite(value))throw new IllegalStateException("Invalid embedding value"); result[i]=value.floatValue(); nonZero|=result[i]!=0;}
        if(!nonZero)throw new IllegalStateException("Embedding must not be zero"); return result;
    }
    private String toPgVector(float[] values){StringJoiner joiner=new StringJoiner(",","[","]"); for(float value:values)joiner.add(Float.toString(value)); return joiner.toString();}
    private String sha256(String content){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content.getBytes(StandardCharsets.UTF_8)));}catch(NoSuchAlgorithmException e){throw new IllegalStateException(e);}}
}
