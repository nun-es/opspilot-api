package com.opspilot.security.ticket;

import com.opspilot.enums.TicketPriority;
import com.opspilot.enums.TicketType;
import com.opspilot.enums.UserStatus;
import com.opspilot.model.Team;
import com.opspilot.model.Tenant;
import com.opspilot.model.Ticket;
import com.opspilot.model.User;
import com.opspilot.repository.TeamMemberRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TicketAuthorizationPolicyTest {

    @Mock
    private TeamMemberRepository teamMemberRepository;

    private TicketAuthorizationPolicy policy;

    @BeforeEach
    void setUp() {
        policy = new TicketAuthorizationPolicy(teamMemberRepository);
    }

    @AfterEach
    void clearAuthentication() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void customerCanViewAndEditOnlyOwnTicketInSameOrganization() {
        Tenant tenant = tenant();
        User owner = user(tenant);
        User otherCustomer = user(tenant);
        Ticket ownTicket = ticket(owner);
        Ticket otherTicket = ticket(otherCustomer);
        authenticate(tenant.getId(), owner.getId(), "CUSTOMER");

        assertDoesNotThrow(() -> policy.assertCanView(ownTicket, tenant.getId()));
        assertDoesNotThrow(() -> policy.assertCanModify(
                ownTicket, tenant.getId(), owner.getId(), TicketOperation.UPDATE_DETAILS));
        assertThrows(AccessDeniedException.class,
                () -> policy.assertCanView(otherTicket, tenant.getId()));
        assertThrows(AccessDeniedException.class, () -> policy.assertCanModify(
                otherTicket, tenant.getId(), owner.getId(), TicketOperation.UPDATE_DETAILS));
        assertThrows(AccessDeniedException.class, () -> policy.assertCanModify(
                ownTicket, tenant.getId(), owner.getId(), TicketOperation.MANAGE_WORKFLOW));

        TicketAccess access = policy.currentAccess(tenant.getId());
        assertEquals(owner.getId(), access.userId());
        assertEquals(TicketAccessScope.REQUESTED, access.scope());
    }

    @Test
    void agentCanAccessDirectAndTeamAssignmentsButNotOtherTickets() {
        Tenant tenant = tenant();
        User requester = user(tenant);
        User agent = user(tenant);
        User anotherAgent = user(tenant);
        Ticket direct = ticket(requester);
        direct.assignTo(agent);
        Ticket assignedToAnotherAgent = ticket(requester);
        assignedToAnotherAgent.assignTo(anotherAgent);
        Team team = team(tenant);
        Ticket teamTicket = ticket(requester);
        teamTicket.assignTo(team);
        authenticate(tenant.getId(), agent.getId(), "AGENT");
        when(teamMemberRepository.existsByTeamIdAndUserId(team.getId(), agent.getId()))
                .thenReturn(true);

        assertDoesNotThrow(() -> policy.assertCanView(direct, tenant.getId()));
        assertDoesNotThrow(() -> policy.assertCanModify(
                direct, tenant.getId(), agent.getId(), TicketOperation.MANAGE_WORKFLOW));
        assertDoesNotThrow(() -> policy.assertCanView(teamTicket, tenant.getId()));
        assertThrows(AccessDeniedException.class,
                () -> policy.assertCanView(assignedToAnotherAgent, tenant.getId()));
        assertThrows(AccessDeniedException.class, () -> policy.assertCanModify(
                direct, tenant.getId(), agent.getId(), TicketOperation.ASSIGN));
        assertEquals(TicketAccessScope.ASSIGNED,
                policy.currentAccess(tenant.getId()).scope());
    }

    @Test
    void managerHasOrganizationWideAccessButNeverCrossTenantAccess() {
        Tenant tenant = tenant();
        Tenant otherTenant = tenant();
        User manager = user(tenant);
        Ticket sameTenantTicket = ticket(user(tenant));
        Ticket otherTenantTicket = ticket(user(otherTenant));
        authenticate(tenant.getId(), manager.getId(), "MANAGER");

        assertDoesNotThrow(() -> policy.assertCanView(sameTenantTicket, tenant.getId()));
        assertDoesNotThrow(() -> policy.assertCanModify(
                sameTenantTicket, tenant.getId(), manager.getId(), TicketOperation.ASSIGN));
        assertThrows(AccessDeniedException.class,
                () -> policy.assertCanView(otherTenantTicket, otherTenant.getId()));
        assertThrows(AccessDeniedException.class,
                () -> policy.currentAccess(otherTenant.getId()));
        assertEquals(TicketAccessScope.ORGANIZATION,
                policy.currentAccess(tenant.getId()).scope());
    }

    private void authenticate(UUID tenantId, UUID userId, String role) {
        Jwt jwt = new Jwt(
                "token",
                Instant.now(),
                Instant.now().plusSeconds(300),
                java.util.Map.of("alg", "none"),
                java.util.Map.of("sub", userId.toString(), "tenantId", tenantId.toString())
        );
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(
                        jwt,
                        jwt,
                        List.of(new SimpleGrantedAuthority("ROLE_" + role))
                )
        );
    }

    private Tenant tenant() {
        UUID id = UUID.randomUUID();
        Tenant tenant = new Tenant("Tenant", "tenant-" + id);
        ReflectionTestUtils.setField(tenant, "id", id);
        return tenant;
    }

    private User user(Tenant tenant) {
        User user = new User(
                tenant,
                "User",
                UUID.randomUUID() + "@example.com",
                "password-hash",
                UserStatus.ACTIVE
        );
        ReflectionTestUtils.setField(user, "id", UUID.randomUUID());
        return user;
    }

    private Ticket ticket(User requester) {
        return new Ticket(
                requester,
                "Ticket",
                "Description",
                TicketType.INCIDENT,
                TicketPriority.HIGH
        );
    }

    private Team team(Tenant tenant) {
        Team team = new Team(tenant, "Support", null);
        ReflectionTestUtils.setField(team, "id", UUID.randomUUID());
        return team;
    }
}
