package com.opspilot.repository;

import com.opspilot.model.Ticket;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TicketRepository extends JpaRepository<Ticket, UUID> {
    @EntityGraph(attributePaths = {
            "service", "requester", "assignedUser", "assignedTeam", "slaPolicy"
    })
    List<Ticket> findAllByTenantId(UUID tenantId);

    @EntityGraph(attributePaths = {
            "service", "requester", "assignedUser", "assignedTeam", "slaPolicy"
    })
    Optional<Ticket> findByIdAndTenantId(UUID id, UUID tenantId);
}
