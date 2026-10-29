package com.opspilot.service;

import com.opspilot.dto.response.IncidentContainmentResponse;
import com.opspilot.enums.IncidentSeverity;
import com.opspilot.enums.TicketPriority;
import com.opspilot.enums.TicketStatus;
import com.opspilot.model.Ticket;
import org.springframework.stereotype.Service;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

@Service
public class IncidentContainmentPriorityService {
    public List<IncidentContainmentResponse.Priority> prioritize(List<Ticket> tickets, IncidentSeverity severity, Instant now) {
        return tickets.stream().filter(this::active).map(ticket -> priority(ticket, severity, now))
                .sorted(Comparator.comparingInt((IncidentContainmentResponse.Priority p) -> rank(p.slaState())).reversed()
                        .thenComparing(p -> p.dueAt() == null ? Instant.MAX : p.dueAt())
                        .thenComparing((IncidentContainmentResponse.Priority p) -> p.ticketPriority().ordinal(), Comparator.reverseOrder())
                        .thenComparing(IncidentContainmentResponse.Priority::unassigned, Comparator.reverseOrder())
                        .thenComparing(IncidentContainmentResponse.Priority::ticketId))
                .toList();
    }

    private IncidentContainmentResponse.Priority priority(Ticket ticket, IncidentSeverity severity, Instant now) {
        List<Target> targets = new ArrayList<>();
        if (ticket.getFirstResponseAt() == null && ticket.getFirstResponseDueAt() != null)
            targets.add(new Target("primeira resposta", ticket.getFirstResponseDueAt(), ticket.getFirstResponseWarningAt()));
        if (ticket.getResolvedAt() == null && ticket.getResolutionDueAt() != null)
            targets.add(new Target("resolução", ticket.getResolutionDueAt(), ticket.getResolutionWarningAt()));
        targets.sort(Comparator.comparing(Target::dueAt));
        Target selected = targets.stream().filter(t -> !t.dueAt().isAfter(now)).findFirst()
                .orElseGet(() -> targets.stream().filter(t -> t.warningAt() != null && !t.warningAt().isAfter(now)).findFirst()
                        .orElse(targets.isEmpty() ? null : targets.getFirst()));
        String state = selected == null ? "NONE" : !selected.dueAt().isAfter(now) ? "BREACHED"
                : selected.warningAt() != null && !selected.warningAt().isAfter(now) ? "RISK" : "ON_TRACK";
        boolean unassigned = ticket.getAssignedUser() == null;
        String urgency = state.equals("BREACHED") || state.equals("RISK") || ticket.getPriority() == TicketPriority.CRITICAL
                || (severity == IncidentSeverity.CRITICAL && unassigned) ? "HIGH"
                : unassigned || ticket.getPriority() == TicketPriority.HIGH ? "MEDIUM" : "LOW";
        List<String> reasons = new ArrayList<>();
        if (state.equals("BREACHED")) reasons.add("SLA de " + selected.label() + " vencido");
        else if (state.equals("RISK")) reasons.add("SLA de " + selected.label() + " em janela de aviso");
        else if (selected != null) reasons.add("prazo de " + selected.label() + " em acompanhamento");
        if (unassigned) reasons.add("ticket sem responsável");
        if (ticket.getPriority() == TicketPriority.CRITICAL) reasons.add("prioridade crítica");
        if (reasons.isEmpty()) reasons.add("ticket ativo em acompanhamento");
        return new IncidentContainmentResponse.Priority(ticket.getId(), ticket.getTitle(), ticket.getPriority(), urgency,
                state, selected == null ? null : selected.dueAt(), selected == null ? null : Duration.between(now, selected.dueAt()).toMinutes(),
                unassigned, String.join("; ", reasons) + ".");
    }

    private boolean active(Ticket ticket) {
        return ticket.getStatus() != TicketStatus.RESOLVED && ticket.getStatus() != TicketStatus.CLOSED
                && ticket.getStatus() != TicketStatus.CANCELLED;
    }
    private int rank(String state) { return switch (state) { case "BREACHED" -> 3; case "RISK" -> 2; case "ON_TRACK" -> 1; default -> 0; }; }
    private record Target(String label, Instant dueAt, Instant warningAt) {}
}
