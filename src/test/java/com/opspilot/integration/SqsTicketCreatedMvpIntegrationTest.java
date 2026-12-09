package com.opspilot.integration;

import com.opspilot.ai.AiProvider;
import com.opspilot.ai.OllamaEmbeddingProvider;
import com.opspilot.dto.ai.TicketAiResult;
import com.opspilot.dto.request.CreateTicketRequest;
import com.opspilot.enums.AiAnalysisStatus;
import com.opspilot.enums.TicketPriority;
import com.opspilot.enums.TicketType;
import com.opspilot.enums.UserStatus;
import com.opspilot.exception.AiProviderTransientException;
import com.opspilot.messaging.config.OutboxDestination;
import com.opspilot.messaging.event.TicketCreatedEvent;
import com.opspilot.messaging.producer.OutboxPublisher;
import com.opspilot.messaging.sqs.consumer.SqsTicketCreatedConsumer;
import com.opspilot.model.ManagedService;
import com.opspilot.model.OutboxEvent;
import com.opspilot.model.SlaPolicy;
import com.opspilot.model.Tenant;
import com.opspilot.model.User;
import com.opspilot.repository.ManagedServiceRepository;
import com.opspilot.repository.OutboxEventRepository;
import com.opspilot.repository.SlaPolicyRepository;
import com.opspilot.repository.TenantRepository;
import com.opspilot.repository.TicketAiAnalysisRepository;
import com.opspilot.repository.TicketRepository;
import com.opspilot.repository.UserRepository;
import com.opspilot.security.AuthenticationUser;
import com.opspilot.service.TicketService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.invocation.InvocationOnMock;
import org.mockito.stubbing.Answer;
import org.springframework.amqp.core.MessagePostProcessor;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.bean.override.convention.TestBean;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.testcontainers.junit.jupiter.Testcontainers;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.DeleteMessageRequest;
import software.amazon.awssdk.services.sqs.model.DeleteMessageResponse;
import software.amazon.awssdk.services.sqs.model.GetQueueAttributesRequest;
import software.amazon.awssdk.services.sqs.model.GetQueueAttributesResponse;
import software.amazon.awssdk.services.sqs.model.Message;
import software.amazon.awssdk.services.sqs.model.MessageSystemAttributeName;
import software.amazon.awssdk.services.sqs.model.QueueAttributeName;
import software.amazon.awssdk.services.sqs.model.ReceiveMessageRequest;
import software.amazon.awssdk.services.sqs.model.ReceiveMessageResponse;
import software.amazon.awssdk.services.sqs.model.SendMessageRequest;
import software.amazon.awssdk.services.sqs.model.SendMessageResponse;
import software.amazon.awssdk.services.sqs.model.SqsException;
import tools.jackson.databind.ObjectMapper;

import javax.sql.DataSource;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * MVP boundary test with the production Spring graph, real polling and PostgreSQL migrations.
 * Only the AWS client, the two Ollama boundaries and unrelated Rabbit correlation publication
 * are simulated. AWS delivery/redelivery is explicitly queued using the actual SendMessage body
 * and attributes. The Outbox scheduler is disabled; its real transactional publisher is invoked
 * deterministically. AWS networking, visibility/redrive and model HTTP behavior are not proved here.
 */
@SpringBootTest(properties = {
        "opspilot.messaging.ticket-created.provider=sqs",
        "opspilot.aws.sqs.enabled=true",
        "opspilot.aws.sqs.region=us-east-1",
        "opspilot.aws.sqs.queue-url=https://sqs.us-east-1.amazonaws.com/123456789012/mvp-ticket-created",
        "opspilot.aws.sqs.verify-on-startup=false",
        "opspilot.aws.sqs.consumer.enabled=true",
        "app.outbox.scheduling-enabled=false",
        "spring.rabbitmq.listener.simple.auto-startup=false",
        "spring.mail.username=test@opspilot.test",
        "spring.mail.password=test-password"
})
@Testcontainers
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class SqsTicketCreatedMvpIntegrationTest extends PostgresIntegrationTest {

    private static final BlockingQueue<Message> DELIVERIES = new LinkedBlockingQueue<>();
    private static final SendMessageResponse SENT =
            SendMessageResponse.builder().messageId("sqs-mvp-message").build();

    // The Consumer thread calls receiveMessage on this mock continuously. Mockito stubbing is not
    // thread-safe (the "last invocation" it stubs is shared per mock), so the mock is stubbed only
    // once, before the Consumer starts. Each test swaps the behavior through these references.
    private static volatile Answer<SendMessageResponse> sendMessageAnswer = invocation -> SENT;
    private static volatile Answer<DeleteMessageResponse> deleteMessageAnswer =
            invocation -> DeleteMessageResponse.builder().build();
    private static final TicketAiResult RESULT = new TicketAiResult(
            TicketPriority.HIGH, TicketType.INCIDENT, null,
            List.of("Inspect payment service logs"), "Payment service unavailable", "Repeated payment failures"
    );

    // Installed before context refresh so the real Consumer can validate its DLQ and start safely.
    @TestBean(methodName = "mockSqsClient", enforceOverride = true)
    private SqsClient sqsClient;
    @MockitoBean private AiProvider aiProvider;
    @MockitoBean private OllamaEmbeddingProvider embeddingProvider;
    // TicketCreated goes to SQS; the correlation request of the same ticket still goes to RabbitMQ.
    @MockitoBean private RabbitTemplate rabbitTemplate;

    @Autowired private TicketService ticketService;
    @Autowired private OutboxPublisher outboxPublisher;
    @Autowired private SqsTicketCreatedConsumer consumer;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private DataSource dataSource;
    @Autowired private TenantRepository tenants;
    @Autowired private UserRepository users;
    @Autowired private ManagedServiceRepository services;
    @Autowired private SlaPolicyRepository slas;
    @Autowired private TicketRepository tickets;
    @Autowired private OutboxEventRepository outbox;
    @Autowired private TicketAiAnalysisRepository analyses;

    private final BlockingQueue<Deletion> deletions = new LinkedBlockingQueue<>();
    private final Map<String, TicketCreatedEvent> deliveredEvents = new ConcurrentHashMap<>();

    static SqsClient mockSqsClient() {
        SqsClient client = mock(SqsClient.class);
        when(client.getQueueAttributes(any(GetQueueAttributesRequest.class)))
                .thenReturn(GetQueueAttributesResponse.builder().attributes(Map.of(
                        QueueAttributeName.REDRIVE_POLICY,
                        "{\"maxReceiveCount\":5,\"deadLetterTargetArn\":\"arn:aws:sqs:us-east-1:123456789012:mvp-ticket-created-dlq\"}"
                )).build());
        when(client.receiveMessage(any(ReceiveMessageRequest.class))).thenAnswer(invocation -> {
            Message delivery = DELIVERIES.poll(100, TimeUnit.MILLISECONDS);
            return ReceiveMessageResponse.builder()
                    .messages(delivery == null ? List.of() : List.of(delivery)).build();
        });
        when(client.sendMessage(any(SendMessageRequest.class)))
                .thenAnswer(invocation -> sendMessageAnswer.answer(invocation));
        when(client.deleteMessage(any(DeleteMessageRequest.class)))
                .thenAnswer(invocation -> deleteMessageAnswer.answer(invocation));
        return client;
    }

    @BeforeEach
    void prepareBoundaries() {
        assertTrue(consumer.isRunning());
        DELIVERIES.clear();
        clearInvocations(sqsClient);
        sendMessageAnswer = invocation -> SENT;
        deleteMessageAnswer = this::recordDeletion;
        when(embeddingProvider.modelName()).thenReturn("nomic-embed-text");
        List<Double> vector = new ArrayList<>(java.util.Collections.nCopies(768, 0.0));
        vector.set(0, 1.0);
        when(embeddingProvider.generateEmbedding(anyString())).thenReturn(vector);
        when(aiProvider.analyzeTicket(anyString(), anyString(), anyString(), anyList(), anyList()))
                .thenReturn(RESULT);
        doAnswer(invocation -> {
            CorrelationData correlation = invocation.getArgument(4);
            correlation.getFuture().complete(new CorrelationData.Confirm(true, null));
            return null;
        }).when(rabbitTemplate).convertAndSend(anyString(), anyString(), any(Object.class),
                any(MessagePostProcessor.class), any(CorrelationData.class));
    }

    /** Records whether the analysis was already committed when the message was deleted. */
    private DeleteMessageResponse recordDeletion(InvocationOnMock invocation) throws Exception {
        DeleteMessageRequest request = invocation.getArgument(0);
        TicketCreatedEvent event = deliveredEvents.get(request.receiptHandle());
        boolean transactionActive = TransactionSynchronizationManager.isActualTransactionActive();
        AnalysisSnapshot committed = null;
        // A fresh JDBC connection cannot see a result that only exists in an uncommitted
        // transaction on the worker connection. This checks commit, not merely saveAndFlush.
        try (var connection = dataSource.getConnection();
             var query = connection.prepareStatement("""
                     SELECT id, status, summary, processing_token, processing_lease_until
                     FROM ticket_ai_analyses WHERE tenant_id = ? AND ticket_id = ?
                     """)) {
            query.setObject(1, event.tenantId());
            query.setObject(2, event.ticketId());
            try (var row = query.executeQuery()) {
                if (row.next()) {
                    committed = new AnalysisSnapshot(row.getObject("id", UUID.class), row.getString("status"),
                            row.getString("summary"), row.getObject("processing_token") == null
                            && row.getObject("processing_lease_until") == null);
                }
            }
        }
        deletions.add(new Deletion(request, transactionActive, committed));
        return DeleteMessageResponse.builder().build();
    }

    @AfterEach
    void cleanUp() {
        SecurityContextHolder.clearContext();
        // Each test completes all queued deliveries before returning. The database is private
        // to this Spring test context; remove pending publication retries before the next case.
        outbox.deleteAll();
    }

    @Test
    void createsPublishesAndCommitsAnalysisBeforeDeletingBothOriginalAndDuplicate() throws Exception {
        UUID ticketId = createTicket();
        OutboxEvent event = pendingEvent(ticketId);
        SendMessageRequest sent = publish(event);

        Message original = deliver(sent, "original-receipt", 1);
        Deletion first = deletionAfterCommit("original-receipt");
        assertEquals(RESULT.summary(), first.analysis().summary());
        assertEquals(AiAnalysisStatus.COMPLETED, analyses.findById(first.analysis().id()).orElseThrow().getStatus());

        Message duplicate = original.toBuilder().receiptHandle("duplicate-receipt")
                .attributes(Map.of(MessageSystemAttributeName.APPROXIMATE_RECEIVE_COUNT, "2")).build();
        deliveredEvents.put(duplicate.receiptHandle(), deliveredEvents.get(original.receiptHandle()));
        DELIVERIES.add(duplicate);
        Deletion second = deletionAfterCommit("duplicate-receipt");

        assertEquals(first.analysis().id(), second.analysis().id());
        assertEquals(1, analyses.findAll().stream().filter(analysis -> analysis.getTicketId().equals(ticketId)).count());
        verify(aiProvider, times(1)).analyzeTicket(anyString(), anyString(), anyString(), anyList(), anyList());
        verify(embeddingProvider, times(1)).generateEmbedding(anyString());
        verify(sqsClient, times(2)).deleteMessage(any(DeleteMessageRequest.class));
    }

    @Test
    void retainsMessageAndReleasesClaimWhenAiFailsThenCompletesOnRedelivery() throws Exception {
        UUID ticketId = createTicket();
        SendMessageRequest sent = publish(pendingEvent(ticketId));
        when(aiProvider.analyzeTicket(anyString(), anyString(), anyString(), anyList(), anyList()))
                .thenThrow(new AiProviderTransientException("Simulated Ollama outage", new RuntimeException("timeout")))
                .thenReturn(RESULT);

        deliver(sent, "failed-receipt", 1);
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
            var pending = analyses.findAll().stream().filter(analysis -> analysis.getTicketId().equals(ticketId))
                    .findFirst().orElseThrow();
            assertEquals(AiAnalysisStatus.PENDING, pending.getStatus());
            assertNull(pending.getProcessingToken());
            assertNull(pending.getProcessingLeaseUntil());
        });
        UUID analysisId = analyses.findAll().stream().filter(analysis -> analysis.getTicketId().equals(ticketId))
                .findFirst().orElseThrow().getId();
        verify(sqsClient, never()).deleteMessage(any(DeleteMessageRequest.class));
        assertTrue(deletions.isEmpty());

        deliver(sent, "redelivery-receipt", 2);
        assertEquals(analysisId, deletionAfterCommit("redelivery-receipt").analysis().id());
        verify(aiProvider, times(2)).analyzeTicket(anyString(), anyString(), anyString(), anyList(), anyList());
        verify(sqsClient, times(1)).deleteMessage(any(DeleteMessageRequest.class));
    }

    @Test
    void keepsOutboxPendingWhenSendFailsAndPublishesTheSameEventOnRetry() {
        UUID ticketId = createTicket();
        OutboxEvent event = pendingEvent(ticketId);
        AtomicInteger sendAttempts = new AtomicInteger();
        sendMessageAnswer = invocation -> {
            if (sendAttempts.getAndIncrement() == 0) {
                throw SqsException.builder().statusCode(503).message("Simulated SQS outage").build();
            }
            return SendMessageResponse.builder().messageId("sqs-retry-message").build();
        };

        outboxPublisher.publishPendingEvents();
        OutboxEvent failed = outbox.findById(event.getId()).orElseThrow();
        assertNull(failed.getPublishedAt());
        assertEquals(1, failed.getAttempts());
        assertNotNull(failed.getLastError());
        assertTrue(failed.getNextAttemptAt().isAfter(failed.getCreatedAt()));

        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
            outboxPublisher.publishPendingEvents();
            assertNotNull(outbox.findById(event.getId()).orElseThrow().getPublishedAt());
        });
        ArgumentCaptor<SendMessageRequest> requests = ArgumentCaptor.forClass(SendMessageRequest.class);
        verify(sqsClient, times(2)).sendMessage(requests.capture());
        assertEquals(requests.getAllValues().get(0).messageBody(), requests.getAllValues().get(1).messageBody());
        assertEquals(event.getId().toString(), requests.getAllValues().get(1).messageAttributes().get("eventId").stringValue());
        assertEquals(1, outbox.findById(event.getId()).orElseThrow().getAttempts());
        verifyNoInteractions(aiProvider);
        verify(sqsClient, never()).deleteMessage(any(DeleteMessageRequest.class));
    }

    private UUID createTicket() {
        String suffix = UUID.randomUUID().toString();
        Tenant tenant = tenants.saveAndFlush(new Tenant("SQS MVP", "sqs-mvp-" + suffix));
        User requester = users.saveAndFlush(new User(tenant, "Requester", suffix + "@example.com", "hash", UserStatus.ACTIVE));
        ManagedService service = services.saveAndFlush(new ManagedService(tenant, "Payments", null));
        slas.saveAndFlush(new SlaPolicy(tenant, service, "MVP SLA", TicketPriority.HIGH, 30, 120));
        var authorities = List.of(new SimpleGrantedAuthority("ROLE_CUSTOMER"));
        SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                new AuthenticationUser(requester, authorities), null, authorities));
        try {
            UUID ticketId = ticketService.create(new CreateTicketRequest("Payment unavailable", "Payment returns 500",
                    TicketType.INCIDENT, TicketPriority.HIGH, service.getId(), null), tenant.getId(), requester.getId()).id();
            assertTrue(tickets.existsById(ticketId));
            return ticketId;
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    private OutboxEvent pendingEvent(UUID ticketId) {
        OutboxEvent event = outbox.findAll().stream()
                .filter(row -> row.getAggregateId().equals(ticketId))
                .filter(row -> row.getEventType().equals(OutboxEvent.TICKET_CREATED))
                .findFirst().orElseThrow();
        assertEquals(OutboxDestination.SQS, event.getDestination());
        assertNull(event.getPublishedAt());
        assertEquals(0, event.getAttempts());
        return event;
    }

    private SendMessageRequest publish(OutboxEvent event) {
        outboxPublisher.publishPendingEvents();
        assertNotNull(outbox.findById(event.getId()).orElseThrow().getPublishedAt());
        ArgumentCaptor<SendMessageRequest> request = ArgumentCaptor.forClass(SendMessageRequest.class);
        verify(sqsClient).sendMessage(request.capture());
        assertEquals("https://sqs.us-east-1.amazonaws.com/123456789012/mvp-ticket-created", request.getValue().queueUrl());
        assertEquals(event.getId().toString(), request.getValue().messageAttributes().get("eventId").stringValue());
        assertEquals(event.getAggregateId().toString(), request.getValue().messageAttributes().get("aggregateId").stringValue());
        assertEquals(event.getTenantId().toString(), request.getValue().messageAttributes().get("tenantId").stringValue());
        return request.getValue();
    }

    private Message deliver(SendMessageRequest sent, String receipt, int receiveCount) throws Exception {
        TicketCreatedEvent event = objectMapper.readValue(sent.messageBody(), TicketCreatedEvent.class);
        Message message = Message.builder().messageId("sqs-mvp-message").receiptHandle(receipt)
                .body(sent.messageBody()).messageAttributes(sent.messageAttributes())
                .attributes(Map.of(MessageSystemAttributeName.APPROXIMATE_RECEIVE_COUNT, Integer.toString(receiveCount))).build();
        deliveredEvents.put(receipt, event);
        DELIVERIES.add(message);
        return message;
    }

    private Deletion deletionAfterCommit(String receipt) throws InterruptedException {
        Deletion deletion = deletions.poll(10, TimeUnit.SECONDS);
        assertNotNull(deletion, "Consumer did not acknowledge delivery: " + receipt);
        assertEquals(receipt, deletion.request().receiptHandle());
        assertFalse(deletion.transactionActive(), "DeleteMessage must happen after the analysis transaction completes");
        assertNotNull(deletion.analysis(), "Analysis must be visible through an independent JDBC connection at DeleteMessage");
        assertEquals("COMPLETED", deletion.analysis().status());
        assertTrue(deletion.analysis().claimCleared());
        return deletion;
    }

    private record AnalysisSnapshot(UUID id, String status, String summary, boolean claimCleared) { }
    private record Deletion(DeleteMessageRequest request, boolean transactionActive, AnalysisSnapshot analysis) { }
}
