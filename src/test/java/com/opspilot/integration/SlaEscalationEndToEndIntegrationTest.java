package com.opspilot.integration;

import com.opspilot.enums.TicketPriority;
import com.opspilot.enums.TicketType;
import com.opspilot.enums.UserStatus;
import com.opspilot.enums.RoleName;
import com.opspilot.messaging.config.RabbitConfig;
import com.opspilot.messaging.event.SlaAlertEvent;
import com.opspilot.messaging.producer.SlaAlertPublisher;
import com.opspilot.model.ManagedService;
import com.opspilot.model.SlaPolicy;
import com.opspilot.model.Tenant;
import com.opspilot.model.Ticket;
import com.opspilot.model.TicketSlaAlert;
import com.opspilot.model.User;
import com.opspilot.model.UserRole;
import com.opspilot.repository.ManagedServiceRepository;
import com.opspilot.repository.SlaPolicyRepository;
import com.opspilot.repository.TenantRepository;
import com.opspilot.repository.TicketRepository;
import com.opspilot.repository.TicketSlaAlertRepository;
import com.opspilot.repository.UserRepository;
import com.opspilot.repository.UserRoleRepository;
import com.opspilot.repository.RoleRepository;
import com.opspilot.scheduler.SlaMonitoringScheduler;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(properties = {
        "app.sla.monitor-interval-ms=86400000",
        "app.sla.publish-interval-ms=86400000",
        "app.sla.retry.initial-interval=10ms",
        "app.sla.retry.max-interval=20ms",
        "spring.mail.properties.mail.smtp.auth=false",
        "spring.mail.properties.mail.smtp.starttls.enable=false",
        "spring.mail.properties.mail.smtp.connectiontimeout=2000",
        "spring.mail.properties.mail.smtp.timeout=2000"
})
@Testcontainers
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class SlaEscalationEndToEndIntegrationTest {

    private static final TestSmtpServer SMTP = new TestSmtpServer();

    @Container
    static PostgreSQLContainer postgres = new PostgreSQLContainer(
            DockerImageName.parse("pgvector/pgvector:pg17")
                    .asCompatibleSubstituteFor("postgres")
    );

    @Container
    static GenericContainer<?> rabbit = RabbitTestContainer.create();

    @DynamicPropertySource
    static void infrastructureProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        registry.add("spring.rabbitmq.host", rabbit::getHost);
        registry.add("spring.rabbitmq.port", () -> rabbit.getMappedPort(5672));
        registry.add("spring.rabbitmq.username", () -> "guest");
        registry.add("spring.rabbitmq.password", () -> "guest");
        registry.add("spring.mail.host", () -> "127.0.0.1");
        registry.add("spring.mail.port", SMTP::port);
        registry.add("spring.mail.username", () -> "no-reply@opspilot.test");
        registry.add("spring.mail.password", () -> "");
    }

    @Autowired TenantRepository tenantRepository;
    @Autowired UserRepository userRepository;
    @Autowired UserRoleRepository userRoleRepository;
    @Autowired RoleRepository roleRepository;
    @Autowired ManagedServiceRepository managedServiceRepository;
    @Autowired SlaPolicyRepository slaPolicyRepository;
    @Autowired TicketRepository ticketRepository;
    @Autowired TicketSlaAlertRepository alertRepository;
    @Autowired SlaMonitoringScheduler monitoringScheduler;
    @Autowired SlaAlertPublisher publisher;
    @Autowired RabbitTemplate rabbitTemplate;
    @Autowired JdbcTemplate jdbcTemplate;
    @Autowired PlatformTransactionManager transactionManager;

    @AfterAll
    static void stopSmtp() {
        SMTP.close();
    }

    @Test
    void monitorPublishesConsumesAndDeliversOnceThroughRealInfrastructure() throws Exception {
        Fixture fixture = createFixture(false);

        monitoringScheduler.execute();
        List<TicketSlaAlert> alerts = alertRepository.findByTenant_Id(
                fixture.tenantId(), Pageable.unpaged()).getContent();
        assertEquals(1, alerts.size());
        TicketSlaAlert alert = alerts.getFirst();
        assertEquals(TicketSlaAlert.Kind.RESOLUTION_WARNING, alert.getKind());
        assertEquals(fixture.assigneeId(), alert.getRecipientUserId());

        publisher.publishPendingAlerts();

        TicketSlaAlert delivered = awaitStatus(
                fixture.tenantId(), alert.getId(), TicketSlaAlert.Status.DELIVERED);
        assertNotNull(delivered.getDeliveredAt());
        assertNotNull(delivered.getLastPublishedAt());

        SmtpMessage email = SMTP.awaitMessages(1, Duration.ofSeconds(10)).getFirst();
        assertTrue(email.recipients().contains("owner-e2e@opspilot.test"));
        jakarta.mail.internet.MimeMessage warningEmail = parse(email);
        assertEquals("[OpsPilot] SLA próximo do vencimento", warningEmail.getSubject());
        String warningBody = (String) warningEmail.getContent();
        assertTrue(warningBody.contains(fixture.ticketId().toString()));
        assertTrue(warningBody.contains("Resolução"));
        assertTrue(warningBody.contains(formatDueAt(alert.getDueAt())));

        rabbitTemplate.convertAndSend(
                RabbitConfig.OPSPILOT_EXCHANGE,
                RabbitConfig.SLA_ALERT_ROUTING_KEY,
                new SlaAlertEvent(alert.getId())
        );

        awaitQueueDrained();
        assertEquals(1, SMTP.messageCount());
        assertEquals(TicketSlaAlert.Status.DELIVERED,
                alertRepository.findByIdAndTenant_Id(alert.getId(), fixture.tenantId())
                        .orElseThrow().getStatus());

        Fixture resolvedFixture = createFixture(false);
        monitoringScheduler.execute();
        TicketSlaAlert obsoleteAlert = alertRepository.findByTenant_Id(
                resolvedFixture.tenantId(), Pageable.unpaged()).getContent().getFirst();
        jdbcTemplate.update("""
                UPDATE tickets
                SET status = 'RESOLVED', resolved_at = CURRENT_TIMESTAMP,
                    resolution_description = 'Recovered before notification'
                WHERE id = ?
                """, resolvedFixture.ticketId());

        publisher.publishPendingAlerts();

        awaitStatus(resolvedFixture.tenantId(), obsoleteAlert.getId(),
                TicketSlaAlert.Status.SKIPPED);
        assertEquals(1, SMTP.messageCount());

        Fixture breachFixture = createFixture(true);
        monitoringScheduler.execute();
        TicketSlaAlert breachAlert = alertRepository.findByTenant_Id(
                breachFixture.tenantId(), Pageable.unpaged()).getContent().getFirst();
        assertEquals(TicketSlaAlert.Kind.RESOLUTION_BREACH, breachAlert.getKind());
        assertEquals(breachFixture.managerId(), breachAlert.getRecipientUserId());

        publisher.publishPendingAlerts();

        awaitStatus(breachFixture.tenantId(), breachAlert.getId(),
                TicketSlaAlert.Status.DELIVERED);
        SmtpMessage breachMessage = SMTP.awaitMessages(2, Duration.ofSeconds(10)).get(1);
        assertTrue(breachMessage.recipients().contains("manager-e2e@opspilot.test"));
        jakarta.mail.internet.MimeMessage breachEmail = parse(breachMessage);
        assertEquals("[OpsPilot] SLA violado - Escalonamento", breachEmail.getSubject());
        String breachBody = (String) breachEmail.getContent();
        assertTrue(breachBody.contains(breachFixture.ticketId().toString()));
        assertTrue(breachBody.contains("Resolução"));
        assertTrue(breachBody.contains(formatDueAt(breachAlert.getDueAt())));
    }

    private Fixture createFixture(boolean breached) {
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        return transaction.execute(status -> {
            String suffix = UUID.randomUUID().toString();
            Tenant tenant = tenantRepository.saveAndFlush(
                    new Tenant("E2E tenant", "e2e-" + suffix));
            User requester = userRepository.saveAndFlush(new User(
                    tenant, "Requester", "requester-" + suffix + "@opspilot.test",
                    "hash", UserStatus.ACTIVE));
            User assignee = userRepository.saveAndFlush(new User(
                    tenant, "Owner", "owner-e2e@opspilot.test",
                    "hash", UserStatus.ACTIVE));
            User manager = null;
            if (breached) {
                manager = userRepository.saveAndFlush(new User(
                        tenant, "Manager", "manager-e2e@opspilot.test",
                        "hash", UserStatus.ACTIVE));
                userRoleRepository.saveAndFlush(new UserRole(
                        manager, roleRepository.findByName(RoleName.MANAGER).orElseThrow()));
            }
            ManagedService managedService = managedServiceRepository.saveAndFlush(
                    new ManagedService(tenant, "Payments " + suffix, null));
            SlaPolicy policy = slaPolicyRepository.saveAndFlush(new SlaPolicy(
                    tenant, managedService, "High", TicketPriority.HIGH, 30, 120));
            Ticket ticket = new Ticket(requester, "Payment database unavailable",
                    "Connection pool exhausted", TicketType.INCIDENT, TicketPriority.HIGH);
            ticket.relateTo(managedService);
            ticket.assignTo(assignee);
            ticket.applySla(policy);
            ticket = ticketRepository.saveAndFlush(ticket);

            Instant now = Instant.now();
            jdbcTemplate.update("""
                    UPDATE tickets
                    SET first_response_due_at = ?, first_response_warning_at = ?,
                        resolution_due_at = ?, resolution_warning_at = ?
                    WHERE id = ?
                    """,
                    Timestamp.from(now.plus(Duration.ofHours(1))),
                    Timestamp.from(now.plus(Duration.ofMinutes(40))),
                    Timestamp.from(breached
                            ? now.minusSeconds(5)
                            : now.plus(Duration.ofMinutes(5))),
                    Timestamp.from(now.minusSeconds(1)),
                    ticket.getId());
            return new Fixture(
                    tenant.getId(), ticket.getId(), assignee.getId(),
                    manager == null ? null : manager.getId());
        });
    }

    private jakarta.mail.internet.MimeMessage parse(SmtpMessage message) throws Exception {
        return new jakarta.mail.internet.MimeMessage(
                jakarta.mail.Session.getInstance(new Properties()),
                new ByteArrayInputStream(message.content().getBytes(StandardCharsets.UTF_8))
        );
    }

    private String formatDueAt(Instant dueAt) {
        return DateTimeFormatter.ofPattern("dd/MM/yyyy 'às' HH:mm")
                .withZone(ZoneId.of("America/Sao_Paulo"))
                .format(dueAt);
    }

    private TicketSlaAlert awaitStatus(
            UUID tenantId,
            UUID alertId,
            TicketSlaAlert.Status expected
    ) {
        Instant deadline = Instant.now().plusSeconds(10);
        while (Instant.now().isBefore(deadline)) {
            TicketSlaAlert alert = alertRepository.findByIdAndTenant_Id(alertId, tenantId)
                    .orElseThrow();
            if (alert.getStatus() == expected) {
                return alert;
            }
            pause();
        }
        throw new AssertionError("SLA alert did not reach status " + expected);
    }

    private void awaitQueueDrained() {
        Instant deadline = Instant.now().plusSeconds(5);
        while (Instant.now().isBefore(deadline)) {
            Integer count = rabbitTemplate.execute(channel ->
                    channel.queueDeclarePassive(RabbitConfig.SLA_ALERT_QUEUE)
                            .getMessageCount());
            if (count == 0) {
                pause();
                pause();
                return;
            }
            pause();
        }
        throw new AssertionError("SLA alert queue did not drain");
    }

    private void pause() {
        try {
            Thread.sleep(50);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(exception);
        }
    }

    private record Fixture(UUID tenantId, UUID ticketId, UUID assigneeId, UUID managerId) {
    }

    private record SmtpMessage(List<String> recipients, String content) {
    }

    private static final class TestSmtpServer implements AutoCloseable {
        private final ServerSocket serverSocket;
        private final List<SmtpMessage> messages = new CopyOnWriteArrayList<>();
        private final Thread thread;
        private volatile boolean closed;
        private volatile Throwable failure;

        private TestSmtpServer() {
            try {
                serverSocket = new ServerSocket(0, 10, InetAddress.getLoopbackAddress());
            } catch (IOException exception) {
                throw new IllegalStateException("Could not start test SMTP server", exception);
            }
            thread = Thread.ofPlatform().name("test-smtp-server").start(this::serve);
        }

        private int port() {
            return serverSocket.getLocalPort();
        }

        private int messageCount() {
            rethrowFailure();
            return messages.size();
        }

        private List<SmtpMessage> awaitMessages(int count, Duration timeout) {
            Instant deadline = Instant.now().plus(timeout);
            while (Instant.now().isBefore(deadline)) {
                rethrowFailure();
                if (messages.size() >= count) {
                    return List.copyOf(messages);
                }
                try {
                    Thread.sleep(25);
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException(exception);
                }
            }
            throw new AssertionError("SMTP server received " + messages.size()
                    + " messages; expected " + count);
        }

        private void serve() {
            while (!closed) {
                try (Socket socket = serverSocket.accept()) {
                    handle(socket);
                } catch (SocketException exception) {
                    if (!closed) {
                        failure = exception;
                    }
                } catch (Throwable throwable) {
                    failure = throwable;
                }
            }
        }

        private void handle(Socket socket) throws IOException {
            socket.setSoTimeout(5_000);
            BufferedReader reader = new BufferedReader(new InputStreamReader(
                    socket.getInputStream(), StandardCharsets.UTF_8));
            BufferedWriter writer = new BufferedWriter(new OutputStreamWriter(
                    socket.getOutputStream(), StandardCharsets.UTF_8));
            reply(writer, "220 localhost OpsPilot test SMTP");

            List<String> recipients = new CopyOnWriteArrayList<>();
            String line;
            while ((line = reader.readLine()) != null) {
                String upper = line.toUpperCase(Locale.ROOT);
                if (upper.startsWith("EHLO") || upper.startsWith("HELO")) {
                    writer.write("250-localhost\r\n250 8BITMIME\r\n");
                    writer.flush();
                } else if (upper.startsWith("MAIL FROM:")) {
                    reply(writer, "250 OK");
                } else if (upper.startsWith("RCPT TO:")) {
                    recipients.add(address(line));
                    reply(writer, "250 OK");
                } else if (upper.equals("DATA")) {
                    reply(writer, "354 End data with <CR><LF>.<CR><LF>");
                    StringBuilder content = new StringBuilder();
                    while ((line = reader.readLine()) != null && !line.equals(".")) {
                        content.append(line.startsWith("..") ? line.substring(1) : line)
                                .append('\n');
                    }
                    messages.add(new SmtpMessage(List.copyOf(recipients), content.toString()));
                    reply(writer, "250 queued");
                } else if (upper.equals("QUIT")) {
                    reply(writer, "221 bye");
                    return;
                } else {
                    reply(writer, "250 OK");
                }
            }
        }

        private String address(String line) {
            int start = line.indexOf('<');
            int end = line.indexOf('>');
            return start >= 0 && end > start
                    ? line.substring(start + 1, end)
                    : line.substring(line.indexOf(':') + 1).trim();
        }

        private void reply(BufferedWriter writer, String response) throws IOException {
            writer.write(response);
            writer.write("\r\n");
            writer.flush();
        }

        private void rethrowFailure() {
            if (failure != null) {
                throw new AssertionError("Test SMTP server failed", failure);
            }
        }

        @Override
        public void close() {
            closed = true;
            try {
                serverSocket.close();
                thread.join(1_000);
            } catch (IOException exception) {
                throw new IllegalStateException(exception);
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(exception);
            }
        }
    }
}
