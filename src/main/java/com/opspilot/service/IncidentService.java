package com.opspilot.service;

import com.opspilot.dto.response.IncidentHistoryResponse;
import com.opspilot.dto.response.IncidentResponse;
import com.opspilot.dto.response.IncidentSummaryResponse;
import com.opspilot.dto.response.IncidentTicketResponse;
import com.opspilot.enums.IncidentAssociationSource;
import com.opspilot.enums.IncidentSeverity;
import com.opspilot.enums.IncidentStatus;
import com.opspilot.exception.IncidentNotFoundException;
import com.opspilot.exception.TicketNotFoundException;
import com.opspilot.exception.UserNotFoundException;
import com.opspilot.model.Incident;
import com.opspilot.model.IncidentHistory;
import com.opspilot.model.IncidentTicket;
import com.opspilot.model.Ticket;
import com.opspilot.model.User;
import com.opspilot.repository.IncidentHistoryRepository;
import com.opspilot.repository.IncidentRepository;
import com.opspilot.repository.IncidentSummaryProjection;
import com.opspilot.repository.IncidentTicketRepository;
import com.opspilot.repository.IncidentTicketView;
import com.opspilot.repository.TicketRepository;
import com.opspilot.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class IncidentService {

    private static final String INCIDENT_CODE_PREFIX = "INC-";
    private static final int INCIDENT_CODE_LENGTH = 8;

    private final IncidentRepository incidentRepository;
    private final IncidentTicketRepository incidentTicketRepository;
    private final IncidentHistoryRepository historyRepository;
    private final TicketRepository ticketRepository;
    private final UserRepository userRepository;
    private final IncidentRealtimeService realtimeService;

    @Transactional(readOnly = true)
    public Page<IncidentResponse> findPage(
            UUID tenantId,
            UUID userId,
            boolean privileged,
            IncidentStatus status,
            IncidentSeverity severity,
            String search,
            String sort,
            Pageable pageable
    ) {
        Page<UUID> ids = incidentRepository.findPageIds(
                tenantId,
                userId,
                privileged,
                status == null ? null : status.name(),
                severity == null ? null : severity.name(),
                normalize(search),
                sort,
                pageable
        );
        if (ids.isEmpty()) {
            return new PageImpl<>(List.of(), pageable, ids.getTotalElements());
        }

        Map<UUID, Incident> incidentsById = findIncidentsById(tenantId, ids.getContent());
        Map<UUID, List<IncidentTicketView>> linksByIncident =
                responseLinks(tenantId, ids.getContent(), userId, privileged);

        List<IncidentResponse> content = ids.getContent().stream()
                .map(incidentsById::get)
                .map(incident -> toResponse(incident, linksOf(incident, linksByIncident)))
                .toList();
        return new PageImpl<>(content, pageable, ids.getTotalElements());
    }

    @Transactional(readOnly = true)
    public IncidentSummaryResponse summary(UUID tenantId, UUID userId, boolean privileged) {
        IncidentSummaryProjection result =
                incidentRepository.summarizeVisible(tenantId, userId, privileged);
        return new IncidentSummaryResponse(
                result.getSuggested(),
                result.getActive(),
                result.getResolved()
        );
    }

    @Transactional(readOnly = true)
    public IncidentResponse find(UUID id, UUID tenantId, UUID userId, boolean privileged) {
        Incident incident = getIncident(id, tenantId);
        List<IncidentTicketView> links = responseLinks(tenantId, List.of(id), userId, privileged)
                .getOrDefault(id, List.of());
        if (!privileged && links.isEmpty()) {
            throw new AccessDeniedException("Incident is not accessible");
        }
        return toResponse(incident, links);
    }

    @Transactional(readOnly = true)
    public List<IncidentResponse> findByTicket(
            UUID ticketId,
            UUID tenantId,
            UUID userId,
            boolean privileged
    ) {
        getTicket(ticketId, tenantId);
        if (!privileged
                && ticketRepository.findAgentAccessibleById(ticketId, tenantId, userId).isEmpty()) {
            throw new AccessDeniedException("Ticket is not accessible");
        }

        List<UUID> incidentIds = incidentTicketRepository
                .findAllByTenantIdAndTicketIdOrderByAssociatedAtDesc(tenantId, ticketId)
                .stream()
                .map(IncidentTicket::getIncidentId)
                .distinct()
                .toList();
        if (incidentIds.isEmpty()) {
            return List.of();
        }

        Map<UUID, Incident> incidentsById = findIncidentsById(tenantId, incidentIds);
        List<Incident> visible = incidentIds.stream()
                .map(incidentsById::get)
                .filter(Objects::nonNull)
                .filter(incident -> incident.getStatus() != IncidentStatus.REJECTED)
                .toList();

        List<UUID> visibleIds = visible.stream().map(Incident::getId).toList();
        Map<UUID, List<IncidentTicketView>> linksByIncident =
                responseLinks(tenantId, visibleIds, userId, privileged);
        return visible.stream()
                .map(incident -> toResponse(incident, linksOf(incident, linksByIncident)))
                .toList();
    }

    @Transactional
    public IncidentResponse confirm(UUID id, UUID tenantId, UUID actorId) {
        Incident incident = getIncident(id, tenantId);
        User actor = getUser(actorId, tenantId);
        IncidentStatus previousStatus = incident.getStatus();

        incident.confirm(actor);

        recordHistory(incident, actor, "INCIDENT_CONFIRMED", "status",
                previousStatus.name(), incident.getStatus().name());
        notifyChanged(incident);
        return toResponse(incident);
    }

    @Transactional
    public IncidentResponse reject(UUID id, UUID tenantId, UUID actorId) {
        Incident incident = getIncident(id, tenantId);
        User actor = getUser(actorId, tenantId);
        IncidentStatus previousStatus = incident.getStatus();

        incident.reject();

        recordHistory(incident, actor, "INCIDENT_REJECTED", "status",
                previousStatus.name(), incident.getStatus().name());
        notifyChanged(incident);
        return toResponse(incident);
    }

    @Transactional
    public IncidentResponse changeStatus(
            UUID id,
            UUID tenantId,
            UUID actorId,
            IncidentStatus status
    ) {
        Incident incident = getIncident(id, tenantId);
        IncidentStatus previousStatus = incident.getStatus();
        if (previousStatus == status) {
            return toResponse(incident);
        }

        User actor = getUser(actorId, tenantId);
        incident.transitionTo(status);

        String action = status == IncidentStatus.RESOLVED ? "INCIDENT_RESOLVED" : "STATUS_CHANGED";
        recordHistory(incident, actor, action, "status", previousStatus.name(), status.name());
        notifyChanged(incident);
        return toResponse(incident);
    }

    @Transactional
    public IncidentResponse changeSeverity(
            UUID id,
            UUID tenantId,
            UUID actorId,
            IncidentSeverity severity
    ) {
        Incident incident = getIncident(id, tenantId);
        IncidentSeverity previousSeverity = incident.getSeverity();
        if (previousSeverity == severity) {
            return toResponse(incident);
        }

        User actor = getUser(actorId, tenantId);
        incident.changeSeverity(severity);

        recordHistory(incident, actor, "SEVERITY_CHANGED", "severity",
                previousSeverity.name(), severity.name());
        notifyChanged(incident);
        return toResponse(incident);
    }

    @Transactional
    public IncidentResponse addTicket(UUID id, UUID tenantId, UUID actorId, UUID ticketId) {
        Incident incident = getIncident(id, tenantId);
        User actor = getUser(actorId, tenantId);
        Ticket ticket = getTicket(ticketId, tenantId);

        boolean alreadyAssociated = incidentTicketRepository
                .existsByTenantIdAndIncidentIdAndTicketId(tenantId, id, ticketId);
        if (!alreadyAssociated) {
            incidentTicketRepository.save(new IncidentTicket(
                    incident,
                    ticket,
                    IncidentAssociationSource.MANUAL,
                    null
            ));
            recordHistory(incident, actor, "TICKET_ASSOCIATED", "ticketId",
                    null, ticketId.toString());
            notifyChanged(incident);
        }
        return toResponse(incident);
    }

    @Transactional
    public IncidentResponse removeTicket(UUID id, UUID tenantId, UUID actorId, UUID ticketId) {
        Incident incident = getIncident(id, tenantId);
        User actor = getUser(actorId, tenantId);
        IncidentTicket link = incidentTicketRepository
                .findByTenantIdAndIncidentIdAndTicketId(tenantId, id, ticketId)
                .orElseThrow(TicketNotFoundException::new);

        incidentTicketRepository.delete(link);

        recordHistory(incident, actor, "TICKET_REMOVED", "ticketId",
                ticketId.toString(), null);
        notifyChanged(incident);
        return toResponse(incident);
    }

    @Transactional(readOnly = true)
    public List<IncidentHistoryResponse> history(
            UUID id,
            UUID tenantId,
            UUID userId,
            boolean privileged
    ) {
        Incident incident = getIncident(id, tenantId);
        assertVisible(incident, userId, privileged);

        return historyRepository.findAllByTenantIdAndIncidentIdOrderByCreatedAtAsc(tenantId, id)
                .stream()
                .map(this::toHistoryResponse)
                .toList();
    }

    private Map<UUID, Incident> findIncidentsById(UUID tenantId, List<UUID> incidentIds) {
        return incidentRepository.findByTenantIdAndIdIn(tenantId, incidentIds).stream()
                .collect(Collectors.toMap(Incident::getId, Function.identity()));
    }

    private Map<UUID, List<IncidentTicketView>> responseLinks(
            UUID tenantId,
            Collection<UUID> incidentIds,
            UUID userId,
            boolean privileged
    ) {
        if (incidentIds.isEmpty()) {
            return Map.of();
        }
        return incidentTicketRepository
                .findResponseLinks(tenantId, incidentIds, userId, privileged)
                .stream()
                .collect(Collectors.groupingBy(
                        IncidentTicketView::incidentId,
                        LinkedHashMap::new,
                        Collectors.toList()
                ));
    }

    private List<IncidentTicketView> linksOf(
            Incident incident,
            Map<UUID, List<IncidentTicketView>> linksByIncident
    ) {
        return linksByIncident.getOrDefault(incident.getId(), List.of());
    }

    /** Builds the response with every linked ticket, as seen by a privileged user. */
    private IncidentResponse toResponse(Incident incident) {
        Map<UUID, List<IncidentTicketView>> linksByIncident = responseLinks(
                incident.getTenant().getId(),
                List.of(incident.getId()),
                null,
                true
        );
        return toResponse(incident, linksOf(incident, linksByIncident));
    }

    private IncidentResponse toResponse(Incident incident, List<IncidentTicketView> links) {
        List<IncidentTicketResponse> tickets = links.stream()
                .map(this::toTicketResponse)
                .toList();
        UUID serviceId = incident.getService() == null ? null : incident.getService().getId();
        String serviceName = incident.getService() == null ? null : incident.getService().getName();
        UUID confirmedById = incident.getConfirmedBy() == null
                ? null
                : incident.getConfirmedBy().getId();
        String confirmedByName = incident.getConfirmedBy() == null
                ? null
                : incident.getConfirmedBy().getName();

        return new IncidentResponse(
                incident.getId(),
                incidentCode(incident),
                incident.getTitle(),
                incident.getDescription(),
                incident.getStatus(),
                incident.getSeverity(),
                serviceId,
                serviceName,
                incident.getCorrelationExplanation(),
                tickets.size(),
                tickets,
                incident.getCreatedAt(),
                incident.getUpdatedAt(),
                incident.getConfirmedAt(),
                incident.getResolvedAt(),
                confirmedById,
                confirmedByName
        );
    }

    private IncidentTicketResponse toTicketResponse(IncidentTicketView link) {
        return new IncidentTicketResponse(
                link.ticketId(),
                link.title(),
                link.priority(),
                link.status(),
                link.serviceId(),
                link.serviceName(),
                link.associationSource(),
                link.similarityScore(),
                link.ticketCreatedAt(),
                link.associatedAt()
        );
    }

    private IncidentHistoryResponse toHistoryResponse(IncidentHistory history) {
        return new IncidentHistoryResponse(
                history.getId(),
                history.getAction(),
                history.getFieldName(),
                history.getOldValue(),
                history.getNewValue(),
                history.getUserId(),
                history.getCreatedAt()
        );
    }

    private String incidentCode(Incident incident) {
        String shortId = incident.getId().toString()
                .substring(0, INCIDENT_CODE_LENGTH)
                .toUpperCase(Locale.ROOT);
        return INCIDENT_CODE_PREFIX + shortId;
    }

    private Incident getIncident(UUID id, UUID tenantId) {
        return incidentRepository.findByIdAndTenantId(id, tenantId)
                .orElseThrow(IncidentNotFoundException::new);
    }

    private Ticket getTicket(UUID id, UUID tenantId) {
        return ticketRepository.findByIdAndTenantId(id, tenantId)
                .orElseThrow(TicketNotFoundException::new);
    }

    private User getUser(UUID id, UUID tenantId) {
        return userRepository.findByIdAndTenantId(id, tenantId)
                .orElseThrow(UserNotFoundException::new);
    }

    private void recordHistory(
            Incident incident,
            User actor,
            String action,
            String fieldName,
            String oldValue,
            String newValue
    ) {
        historyRepository.save(
                IncidentHistory.create(incident, actor, action, fieldName, oldValue, newValue));
    }

    private void assertVisible(Incident incident, UUID userId, boolean privileged) {
        if (privileged) {
            return;
        }
        boolean accessible = incidentTicketRepository.existsAccessibleByIncidentId(
                incident.getTenant().getId(),
                incident.getId(),
                userId
        );
        if (!accessible) {
            throw new AccessDeniedException("Incident is not accessible");
        }
    }

    private String normalize(String value) {
        return value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
    }

    private void notifyChanged(Incident incident) {
        realtimeService.publishAfterCommit(
                incident.getTenant().getId(),
                incident.getId(),
                incident.getStatus()
        );
    }
}
