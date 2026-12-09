package com.opspilot.service;

import com.opspilot.dto.response.IncidentContainmentResponse.Priority;
import com.opspilot.enums.IncidentSeverity;
import com.opspilot.enums.TicketPriority;
import com.opspilot.enums.TicketStatus;
import com.opspilot.model.Ticket;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Orders the active tickets of an incident by SLA urgency: breached first, then
 * in warning, then by nearest deadline, ticket priority and missing assignee.
 */
@Service
public class IncidentContainmentPriorityService {

    private static final String STATE_BREACHED = "BREACHED";
    private static final String STATE_RISK = "RISK";
    private static final String STATE_ON_TRACK = "ON_TRACK";
    private static final String STATE_NONE = "NONE";

    private static final String URGENCY_HIGH = "HIGH";
    private static final String URGENCY_MEDIUM = "MEDIUM";
    private static final String URGENCY_LOW = "LOW";

    private static final Set<TicketStatus> FINISHED_STATUSES = EnumSet.of(
            TicketStatus.RESOLVED,
            TicketStatus.CLOSED,
            TicketStatus.CANCELLED
    );

    private static final Comparator<Priority> BY_URGENCY = Comparator
            .comparingInt((Priority priority) -> rank(priority.slaState())).reversed()
            .thenComparing(priority -> priority.dueAt() == null ? Instant.MAX : priority.dueAt())
            .thenComparing(
                    (Priority priority) -> priority.ticketPriority().ordinal(),
                    Comparator.reverseOrder()
            )
            .thenComparing(Priority::unassigned, Comparator.reverseOrder())
            .thenComparing(Priority::ticketId);

    public List<Priority> prioritize(List<Ticket> tickets, IncidentSeverity severity, Instant now) {
        return tickets.stream()
                .filter(ticket -> !FINISHED_STATUSES.contains(ticket.getStatus()))
                .map(ticket -> priority(ticket, severity, now))
                .sorted(BY_URGENCY)
                .toList();
    }

    private Priority priority(Ticket ticket, IncidentSeverity severity, Instant now) {
        SlaTarget target = selectTarget(pendingTargets(ticket), now);
        String state = slaState(target, now);
        boolean unassigned = ticket.getAssignedUser() == null;

        return new Priority(
                ticket.getId(),
                ticket.getTitle(),
                ticket.getPriority(),
                urgency(ticket, severity, state, unassigned),
                state,
                target == null ? null : target.dueAt(),
                target == null ? null : Duration.between(now, target.dueAt()).toMinutes(),
                unassigned,
                reason(ticket, target, state, unassigned)
        );
    }

    /** SLA obligations not fulfilled yet, ordered by deadline. */
    private List<SlaTarget> pendingTargets(Ticket ticket) {
        List<SlaTarget> targets = new ArrayList<>();
        if (ticket.getFirstResponseAt() == null && ticket.getFirstResponseDueAt() != null) {
            targets.add(new SlaTarget(
                    "primeira resposta",
                    ticket.getFirstResponseDueAt(),
                    ticket.getFirstResponseWarningAt()
            ));
        }
        if (ticket.getResolvedAt() == null && ticket.getResolutionDueAt() != null) {
            targets.add(new SlaTarget(
                    "resolução",
                    ticket.getResolutionDueAt(),
                    ticket.getResolutionWarningAt()
            ));
        }
        targets.sort(Comparator.comparing(SlaTarget::dueAt));
        return targets;
    }

    /** The first breached target, else the first in warning, else the nearest one. */
    private SlaTarget selectTarget(List<SlaTarget> targets, Instant now) {
        return targets.stream()
                .filter(target -> target.isBreached(now))
                .findFirst()
                .or(() -> targets.stream().filter(target -> target.isInWarning(now)).findFirst())
                .orElse(targets.isEmpty() ? null : targets.getFirst());
    }

    private String slaState(SlaTarget target, Instant now) {
        if (target == null) {
            return STATE_NONE;
        }
        if (target.isBreached(now)) {
            return STATE_BREACHED;
        }
        if (target.isInWarning(now)) {
            return STATE_RISK;
        }
        return STATE_ON_TRACK;
    }

    private String urgency(
            Ticket ticket,
            IncidentSeverity severity,
            String state,
            boolean unassigned
    ) {
        boolean slaUnderPressure = state.equals(STATE_BREACHED) || state.equals(STATE_RISK);
        boolean critical = ticket.getPriority() == TicketPriority.CRITICAL;
        boolean criticalIncidentWithoutOwner = severity == IncidentSeverity.CRITICAL && unassigned;

        if (slaUnderPressure || critical || criticalIncidentWithoutOwner) {
            return URGENCY_HIGH;
        }
        if (unassigned || ticket.getPriority() == TicketPriority.HIGH) {
            return URGENCY_MEDIUM;
        }
        return URGENCY_LOW;
    }

    private String reason(Ticket ticket, SlaTarget target, String state, boolean unassigned) {
        List<String> reasons = new ArrayList<>();
        if (state.equals(STATE_BREACHED)) {
            reasons.add("SLA de " + target.label() + " vencido");
        } else if (state.equals(STATE_RISK)) {
            reasons.add("SLA de " + target.label() + " em janela de aviso");
        } else if (target != null) {
            reasons.add("prazo de " + target.label() + " em acompanhamento");
        }
        if (unassigned) {
            reasons.add("ticket sem responsável");
        }
        if (ticket.getPriority() == TicketPriority.CRITICAL) {
            reasons.add("prioridade crítica");
        }
        if (reasons.isEmpty()) {
            reasons.add("ticket ativo em acompanhamento");
        }
        return String.join("; ", reasons) + ".";
    }

    private static int rank(String state) {
        return switch (state) {
            case STATE_BREACHED -> 3;
            case STATE_RISK -> 2;
            case STATE_ON_TRACK -> 1;
            default -> 0;
        };
    }

    private record SlaTarget(String label, Instant dueAt, Instant warningAt) {

        boolean isBreached(Instant now) {
            return !dueAt.isAfter(now);
        }

        boolean isInWarning(Instant now) {
            return warningAt != null && !warningAt.isAfter(now);
        }
    }
}
