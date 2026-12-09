package com.opspilot.integration;

import com.opspilot.dto.request.UserRequest;
import com.opspilot.enums.RoleName;
import com.opspilot.messaging.config.OutboxDestination;
import com.opspilot.messaging.event.TicketCorrelationRequestedEvent;
import com.opspilot.messaging.event.TicketResolvedEvent;
import com.opspilot.messaging.event.UserInvitationEvent;
import com.opspilot.messaging.producer.OutboxPublisher;
import com.opspilot.model.OutboxEvent;
import com.opspilot.model.Tenant;
import com.opspilot.model.User;
import com.opspilot.repository.OutboxEventRepository;
import com.opspilot.repository.TenantRepository;
import com.opspilot.repository.UserInvitationRepository;
import com.opspilot.repository.UserRepository;
import com.opspilot.service.UserService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.amqp.AmqpConnectException;
import org.springframework.amqp.core.MessagePostProcessor;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.net.ConnectException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

import static com.opspilot.messaging.config.RabbitConfig.OPSPILOT_EXCHANGE;
import static com.opspilot.messaging.config.RabbitConfig.TICKET_CORRELATION_ROUTING_KEY;
import static com.opspilot.messaging.config.RabbitConfig.TICKET_RESOLVED_ROUTING_KEY;
import static com.opspilot.messaging.config.RabbitConfig.USER_INVITED_ROUTING_KEY;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;

/**
 * Every event that leaves the application goes through the outbox: it is
 * stored with the change that caused it and survives a broker outage.
 */
@SpringBootTest(properties = {
        "spring.rabbitmq.listener.simple.auto-startup=false",
        "spring.mail.username=test@opspilot.com",
        "spring.mail.password=test-password",
        "app.outbox.retry.initial-interval=1ms",
        "app.outbox.retry.max-interval=1ms"
})
@Testcontainers
class OutboxIntegrationTest extends PostgresIntegrationTest {

    @Autowired private ApplicationEventPublisher eventPublisher;
    @Autowired private PlatformTransactionManager transactionManager;
    @Autowired private OutboxEventRepository outboxRepository;
    @Autowired private OutboxPublisher outboxPublisher;
    @Autowired private TenantRepository tenantRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private UserInvitationRepository invitationRepository;
    @Autowired private UserService userService;

    @MockitoBean private RabbitTemplate rabbitTemplate;

    private Tenant tenant;
    private TransactionTemplate transaction;

    @BeforeEach
    void setUp() {
        String slug = "outbox-" + UUID.randomUUID();
        tenant = tenantRepository.saveAndFlush(new Tenant("Outbox tenant", slug));
        transaction = new TransactionTemplate(transactionManager);
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void ticketEventsAreStoredWithTheCommittedTransaction() {
        UUID ticketId = UUID.randomUUID();
        TicketResolvedEvent resolved = new TicketResolvedEvent(tenant.getId(), ticketId);
        TicketCorrelationRequestedEvent correlation =
                new TicketCorrelationRequestedEvent(ticketId, tenant.getId());

        transaction.executeWithoutResult(status -> {
            eventPublisher.publishEvent(resolved);
            eventPublisher.publishEvent(correlation);
        });

        List<OutboxEvent> stored = eventsOf(ticketId);
        assertEquals(2, stored.size());
        assertEquals(resolved, only(stored, OutboxEvent.TICKET_RESOLVED).toMessage());
        assertEquals(correlation, only(stored, OutboxEvent.TICKET_CORRELATION_REQUESTED).toMessage());
        stored.forEach(event -> {
            assertEquals(OutboxDestination.RABBITMQ, event.getDestination());
            assertNull(event.getPublishedAt());
        });
        verify(rabbitTemplate, never()).convertAndSend(
                anyString(), anyString(), any(Object.class),
                any(MessagePostProcessor.class), any(CorrelationData.class));
    }

    @Test
    void rolledBackTransactionLeavesNoEvent() {
        UUID ticketId = UUID.randomUUID();

        transaction.executeWithoutResult(status -> {
            eventPublisher.publishEvent(new TicketResolvedEvent(tenant.getId(), ticketId));
            status.setRollbackOnly();
        });

        assertTrue(eventsOf(ticketId).isEmpty());
    }

    @Test
    void eventPublishedOutsideTransactionFailsInsteadOfBeingLost() {
        UUID ticketId = UUID.randomUUID();

        assertThrows(IllegalTransactionStateException.class, () -> eventPublisher.publishEvent(
                new TicketCorrelationRequestedEvent(ticketId, tenant.getId())));

        assertTrue(eventsOf(ticketId).isEmpty());
    }

    @Test
    void ticketEventsArePublishedToTheirRoutingKeys() {
        UUID ticketId = UUID.randomUUID();
        TicketResolvedEvent resolved = new TicketResolvedEvent(tenant.getId(), ticketId);
        TicketCorrelationRequestedEvent correlation =
                new TicketCorrelationRequestedEvent(ticketId, tenant.getId());
        transaction.executeWithoutResult(status -> {
            eventPublisher.publishEvent(resolved);
            eventPublisher.publishEvent(correlation);
        });
        brokerAcknowledges();

        outboxPublisher.publishPendingEvents();

        verify(rabbitTemplate).convertAndSend(eq(OPSPILOT_EXCHANGE), eq(TICKET_RESOLVED_ROUTING_KEY),
                eq(resolved), any(MessagePostProcessor.class), any(CorrelationData.class));
        verify(rabbitTemplate).convertAndSend(eq(OPSPILOT_EXCHANGE), eq(TICKET_CORRELATION_ROUTING_KEY),
                eq(correlation), any(MessagePostProcessor.class), any(CorrelationData.class));
        eventsOf(ticketId).forEach(event -> assertNotNull(event.getPublishedAt()));
    }

    @Test
    void invitationSurvivesBrokerOutageAndTokenIsRemovedAfterDelivery() throws Exception {
        authenticateAsAdmin();
        doThrow(new AmqpConnectException(new ConnectException("broker down")))
                .when(rabbitTemplate).convertAndSend(anyString(), anyString(), any(Object.class),
                        any(MessagePostProcessor.class), any(CorrelationData.class));

        // Creating the user no longer depends on the broker.
        UUID userId = userService.createUser(
                new UserRequest("Invited", "outbox-" + UUID.randomUUID() + "@opspilot.com", RoleName.AGENT),
                tenant.getId()
        ).id();
        outboxPublisher.publishPendingEvents();

        OutboxEvent pending = only(eventsOf(userId), OutboxEvent.USER_INVITED);
        assertNull(pending.getPublishedAt());
        assertEquals(1, pending.getAttempts());
        assertTrue(pending.getLastError().startsWith("AmqpConnectException"));

        reset(rabbitTemplate);
        brokerAcknowledges();
        outboxPublisher.publishPendingEvents();

        ArgumentCaptor<Object> message = ArgumentCaptor.forClass(Object.class);
        verify(rabbitTemplate).convertAndSend(eq(OPSPILOT_EXCHANGE), eq(USER_INVITED_ROUTING_KEY),
                message.capture(), any(MessagePostProcessor.class), any(CorrelationData.class));
        UserInvitationEvent sent = (UserInvitationEvent) message.getValue();
        User user = userRepository.findById(userId).orElseThrow();
        assertEquals(user.getEmail(), sent.email());
        assertTrue(invitationRepository.findByTokenHash(sha256(sent.invitationToken())).isPresent());

        OutboxEvent published = only(eventsOf(userId), OutboxEvent.USER_INVITED);
        assertNotNull(published.getPublishedAt());
        assertFalse(published.getPayload().containsKey("invitationToken"));
    }

    private List<OutboxEvent> eventsOf(UUID aggregateId) {
        return outboxRepository.findAll().stream()
                .filter(event -> event.getAggregateId().equals(aggregateId))
                .toList();
    }

    private OutboxEvent only(List<OutboxEvent> events, String type) {
        List<OutboxEvent> matching = events.stream()
                .filter(event -> event.getEventType().equals(type))
                .toList();
        assertEquals(1, matching.size(), "events of type " + type);
        return matching.getFirst();
    }

    private void brokerAcknowledges() {
        doAnswer(invocation -> {
            CorrelationData correlation = invocation.getArgument(4);
            correlation.getFuture().complete(new CorrelationData.Confirm(true, null));
            return null;
        }).when(rabbitTemplate).convertAndSend(anyString(), anyString(), any(Object.class),
                any(MessagePostProcessor.class), any(CorrelationData.class));
    }

    private void authenticateAsAdmin() {
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(
                        "admin", null, List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))));
    }

    private String sha256(String token) throws Exception {
        byte[] hash = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
        return Base64.getUrlEncoder().withoutPadding().encodeToString(hash);
    }
}
