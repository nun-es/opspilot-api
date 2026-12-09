package com.opspilot.service;

import com.opspilot.dto.request.UserRequest;
import com.opspilot.dto.response.UserResponse;
import com.opspilot.enums.RoleName;
import com.opspilot.enums.UserStatus;
import com.opspilot.mapper.UserMapper;
import com.opspilot.messaging.config.OutboxDestination;
import com.opspilot.messaging.event.UserInvitationEvent;
import com.opspilot.model.OutboxEvent;
import com.opspilot.repository.OutboxEventRepository;
import com.opspilot.model.Role;
import com.opspilot.model.Tenant;
import com.opspilot.model.User;
import com.opspilot.model.UserRole;
import com.opspilot.repository.RoleRepository;
import com.opspilot.repository.TenantRepository;
import com.opspilot.repository.UserRepository;
import com.opspilot.repository.UserRoleRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.util.Optional;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class UserServiceTest {

    @Mock
    private UserRepository userRepository;
    @Mock
    private UserMapper userMapper;
    @Mock
    private RoleRepository roleRepository;
    @Mock
    private TenantRepository tenantRepository;
    @Mock
    private UserRoleRepository userRoleRepository;
    @Mock
    private OutboxEventRepository outboxEventRepository;
    @Mock
    private UserInvitationService invitationService;

    private UserService userService;

    @BeforeEach
    void setUp() {
        userService = new UserService(
                userRepository,
                userMapper,
                roleRepository,
                tenantRepository,
                userRoleRepository,
                outboxEventRepository,
                invitationService
        );
    }

    @Test
    void shouldCreateInvitedUserInAuthenticatedTenantAndPublishInvitation() {
        UUID tenantId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        Tenant tenant = tenant(tenantId);
        Role role = role(RoleName.AGENT);
        UserRequest request = new UserRequest("New User", " NEW.USER@Example.COM ", RoleName.AGENT);
        UserResponse expected = new UserResponse(
                userId, "New User", "new.user@example.com", UserStatus.INVITED, Instant.now(), Instant.now()
        );

        when(tenantRepository.findById(tenantId)).thenReturn(Optional.of(tenant));
        when(roleRepository.findByName(RoleName.AGENT)).thenReturn(Optional.of(role));
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> {
            User saved = invocation.getArgument(0);
            ReflectionTestUtils.setField(saved, "id", userId);
            return saved;
        });
        when(invitationService.createInvitation(any(User.class))).thenReturn("plain-invitation-token");
        when(userMapper.toResponse(any(User.class))).thenReturn(expected);

        UserResponse response = userService.createUser(request, tenantId);

        assertSame(expected, response);
        ArgumentCaptor<User> userCaptor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(userCaptor.capture());
        User savedUser = userCaptor.getValue();
        assertSame(tenant, savedUser.getTenant());
        assertEquals("New User", savedUser.getName());
        assertEquals("new.user@example.com", savedUser.getEmail());
        assertEquals(UserStatus.INVITED, savedUser.getStatus());
        assertNull(savedUser.getPasswordHash());

        ArgumentCaptor<UserRole> userRoleCaptor = ArgumentCaptor.forClass(UserRole.class);
        verify(userRoleRepository).save(userRoleCaptor.capture());
        assertSame(savedUser, userRoleCaptor.getValue().getUser());
        assertSame(role, userRoleCaptor.getValue().getRole());
        verify(invitationService).createInvitation(savedUser);
        ArgumentCaptor<OutboxEvent> outboxCaptor = ArgumentCaptor.forClass(OutboxEvent.class);
        verify(outboxEventRepository).save(outboxCaptor.capture());
        OutboxEvent invitation = outboxCaptor.getValue();
        assertEquals(OutboxEvent.USER_INVITED, invitation.getEventType());
        assertEquals(OutboxDestination.RABBITMQ, invitation.getDestination());
        assertEquals(tenantId, invitation.getTenantId());
        assertEquals(new UserInvitationEvent(
                userId,
                "New User",
                "new.user@example.com",
                "plain-invitation-token"
        ), invitation.toMessage());
        verify(userMapper).toResponse(savedUser);
    }

    @Test
    void shouldStopBeforeWritingWhenAuthenticatedTenantDoesNotExist() {
        UUID tenantId = UUID.randomUUID();
        when(tenantRepository.findById(tenantId)).thenReturn(Optional.empty());

        IllegalStateException exception = assertThrows(
                IllegalStateException.class,
                () -> userService.createUser(validRequest(), tenantId)
        );

        assertEquals("Tenant not found", exception.getMessage());
        verifyNoInteractions(roleRepository, userRepository, userRoleRepository, invitationService, outboxEventRepository, userMapper);
    }

    @Test
    void shouldStopBeforeCreatingUserWhenRequestedRoleDoesNotExist() {
        UUID tenantId = UUID.randomUUID();
        when(tenantRepository.findById(tenantId)).thenReturn(Optional.of(tenant(tenantId)));
        when(roleRepository.findByName(RoleName.AGENT)).thenReturn(Optional.empty());

        IllegalStateException exception = assertThrows(
                IllegalStateException.class,
                () -> userService.createUser(validRequest(), tenantId)
        );

        assertEquals("Role not found", exception.getMessage());
        verifyNoInteractions(userRepository, userRoleRepository, invitationService, outboxEventRepository, userMapper);
    }

    @Test
    void shouldNotPublishEventWhenInvitationPersistenceFails() {
        UUID tenantId = UUID.randomUUID();
        stubTenantRoleAndUserPersistence(tenantId);
        when(invitationService.createInvitation(any(User.class)))
                .thenThrow(new IllegalStateException("invitation persistence failed"));

        IllegalStateException exception = assertThrows(
                IllegalStateException.class,
                () -> userService.createUser(validRequest(), tenantId)
        );

        assertEquals("invitation persistence failed", exception.getMessage());
        verifyNoInteractions(outboxEventRepository, userMapper);
    }

    @Test
    void shouldPropagateOutboxFailureSoTransactionCanRollBack() {
        UUID tenantId = UUID.randomUUID();
        stubTenantRoleAndUserPersistence(tenantId);
        when(invitationService.createInvitation(any(User.class))).thenReturn("token");
        when(outboxEventRepository.save(any(OutboxEvent.class)))
                .thenThrow(new IllegalStateException("outbox write failed"));

        IllegalStateException exception = assertThrows(
                IllegalStateException.class,
                () -> userService.createUser(validRequest(), tenantId)
        );

        assertEquals("outbox write failed", exception.getMessage());
        verifyNoInteractions(userMapper);
    }

    @Test
    void shouldListUsersUsingOnlyTheAuthenticatedTenant() {
        UUID tenantId = UUID.randomUUID();
        UUID anotherTenantId = UUID.randomUUID();
        User tenantUser = mock(User.class);
        UserResponse expected = new UserResponse(
                UUID.randomUUID(), "Tenant User", "user@tenant.com", UserStatus.ACTIVE, Instant.now(), Instant.now()
        );
        when(tenantRepository.findById(tenantId)).thenReturn(Optional.of(tenant(tenantId)));
        when(userRepository.findAllByTenantIdOrderByNameAsc(tenantId)).thenReturn(List.of(tenantUser));
        when(userMapper.toResponseList(List.of(tenantUser))).thenReturn(List.of(expected));

        assertEquals(List.of(expected), userService.findAllByTenant(tenantId));

        verify(userRepository).findAllByTenantIdOrderByNameAsc(tenantId);
        verify(userRepository, never()).findAllByTenantIdOrderByNameAsc(anotherTenantId);
    }

    private void stubTenantRoleAndUserPersistence(UUID tenantId) {
        when(tenantRepository.findById(tenantId)).thenReturn(Optional.of(tenant(tenantId)));
        when(roleRepository.findByName(RoleName.AGENT)).thenReturn(Optional.of(role(RoleName.AGENT)));
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> {
            User user = invocation.getArgument(0);
            ReflectionTestUtils.setField(user, "id", UUID.randomUUID());
            return user;
        });
    }

    private UserRequest validRequest() {
        return new UserRequest("New User", "new.user@example.com", RoleName.AGENT);
    }

    private Tenant tenant(UUID id) {
        Tenant tenant = new Tenant("OpsPilot", "opspilot");
        ReflectionTestUtils.setField(tenant, "id", id);
        return tenant;
    }

    private Role role(RoleName name) {
        return mock(Role.class, name.name());
    }
}
