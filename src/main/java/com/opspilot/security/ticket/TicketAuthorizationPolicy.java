package com.opspilot.security.ticket;

import com.opspilot.enums.RoleName;
import com.opspilot.model.Ticket;
import com.opspilot.repository.TeamMemberRepository;
import com.opspilot.security.AuthenticationUser;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Component
public class TicketAuthorizationPolicy {

    private final TeamMemberRepository teamMemberRepository;

    public TicketAuthorizationPolicy(TeamMemberRepository teamMemberRepository) {
        this.teamMemberRepository = teamMemberRepository;
    }

    public TicketAccess currentAccess(UUID tenantId) {
        Actor actor = currentActor();
        assertSameTenant(actor, tenantId);

        if (actor.hasAny(RoleName.ADMIN, RoleName.MANAGER)) {
            return new TicketAccess(actor.userId(), TicketAccessScope.ORGANIZATION);
        }
        if (actor.has(RoleName.AGENT)) {
            return new TicketAccess(actor.userId(), TicketAccessScope.ASSIGNED);
        }
        if (actor.has(RoleName.CUSTOMER)) {
            return new TicketAccess(actor.userId(), TicketAccessScope.REQUESTED);
        }
        throw denied();
    }

    public void assertCanCreate(UUID tenantId, UUID requesterId) {
        Actor actor = currentActor();
        assertSameTenant(actor, tenantId);
        if (!actor.userId().equals(requesterId) || actor.roles().isEmpty()) {
            throw denied();
        }
    }

    public void assertCanView(Ticket ticket, UUID tenantId) {
        Actor actor = currentActor();
        assertTicketTenant(ticket, tenantId);
        assertSameTenant(actor, tenantId);
        if (!canView(actor, ticket)) {
            throw denied();
        }
    }

    public void assertCanModify(
            Ticket ticket,
            UUID tenantId,
            UUID actorUserId,
            TicketOperation operation
    ) {
        Actor actor = currentActor();
        assertTicketTenant(ticket, tenantId);
        assertSameTenant(actor, tenantId);
        if (!actor.userId().equals(actorUserId) || !canModify(actor, ticket, operation)) {
            throw denied();
        }
    }

    private boolean canView(Actor actor, Ticket ticket) {
        if (actor.hasAny(RoleName.ADMIN, RoleName.MANAGER)) {
            return true;
        }
        if (actor.has(RoleName.AGENT)) {
            return assignedToAgent(ticket, actor.userId());
        }
        return actor.has(RoleName.CUSTOMER)
                && ticket.getRequester().getId().equals(actor.userId());
    }

    private boolean canModify(Actor actor, Ticket ticket, TicketOperation operation) {
        if (actor.hasAny(RoleName.ADMIN, RoleName.MANAGER)) {
            return true;
        }
        if (operation == TicketOperation.ASSIGN) {
            return false;
        }
        if (actor.has(RoleName.AGENT)) {
            return assignedToAgent(ticket, actor.userId());
        }
        return operation == TicketOperation.UPDATE_DETAILS
                && actor.has(RoleName.CUSTOMER)
                && ticket.getRequester().getId().equals(actor.userId());
    }

    private boolean assignedToAgent(Ticket ticket, UUID userId) {
        if (ticket.getAssignedUser() != null
                && ticket.getAssignedUser().getId().equals(userId)) {
            return true;
        }
        return ticket.getAssignedTeam() != null
                && teamMemberRepository.existsByTeamIdAndUserId(
                ticket.getAssignedTeam().getId(), userId);
    }

    private void assertTicketTenant(Ticket ticket, UUID tenantId) {
        if (!ticket.getTenant().getId().equals(tenantId)) {
            throw denied();
        }
    }

    private void assertSameTenant(Actor actor, UUID tenantId) {
        if (!actor.tenantId().equals(tenantId)) {
            throw denied();
        }
    }

    private Actor currentActor() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()) {
            throw denied();
        }

        UUID userId;
        UUID tenantId;
        if (authentication.getPrincipal() instanceof AuthenticationUser principal) {
            userId = principal.getUser().getId();
            tenantId = principal.getUser().getTenant().getId();
        } else {
            Jwt jwt = authentication.getPrincipal() instanceof Jwt principalJwt
                    ? principalJwt
                    : authentication.getCredentials() instanceof Jwt credentialsJwt
                    ? credentialsJwt
                    : null;
            if (jwt == null) {
                throw denied();
            }
            try {
                userId = UUID.fromString(jwt.getSubject());
                tenantId = UUID.fromString(jwt.getClaimAsString("tenantId"));
            } catch (RuntimeException exception) {
                throw denied();
            }
        }

        Set<RoleName> roles = authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .filter(authority -> authority.startsWith("ROLE_"))
                .map(authority -> authority.substring("ROLE_".length()))
                .flatMap(name -> {
                    try {
                        return java.util.stream.Stream.of(RoleName.valueOf(name));
                    } catch (IllegalArgumentException exception) {
                        return java.util.stream.Stream.empty();
                    }
                })
                .collect(Collectors.toCollection(() -> EnumSet.noneOf(RoleName.class)));

        return new Actor(userId, tenantId, roles);
    }

    private AccessDeniedException denied() {
        return new AccessDeniedException("Ticket access denied");
    }

    private record Actor(UUID userId, UUID tenantId, Set<RoleName> roles) {
        private boolean has(RoleName role) {
            return roles.contains(role);
        }

        private boolean hasAny(RoleName... expected) {
            return java.util.Arrays.stream(expected).anyMatch(roles::contains);
        }
    }
}
