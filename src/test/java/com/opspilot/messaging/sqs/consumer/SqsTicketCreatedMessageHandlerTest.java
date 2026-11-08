package com.opspilot.messaging.sqs.consumer;

import com.opspilot.dto.response.TicketAiAnalysisResponse;
import com.opspilot.exception.AiProviderTransientException;
import com.opspilot.messaging.config.SqsConsumerProperties;
import com.opspilot.messaging.config.SqsProperties;
import com.opspilot.messaging.event.TicketCreatedEvent;
import com.opspilot.service.TicketAiAnalysisPersistenceService;
import com.opspilot.service.TicketAiService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.DeleteMessageRequest;
import software.amazon.awssdk.services.sqs.model.Message;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

class SqsTicketCreatedMessageHandlerTest {

    private static final String QUEUE_URL =
            "https://sqs.us-east-1.amazonaws.com/123456789012/opspilot-ticket-created";

    private final ObjectMapper objectMapper = new ObjectMapper();
    private SqsClient sqsClient;
    private TicketAiService ticketAiService;
    private TicketAiAnalysisPersistenceService persistenceService;
    private SqsVisibilityManager visibilityManager;
    private SqsVisibilityManager.VisibilityLease lease;
    private SqsTicketCreatedMessageHandler handler;

    @BeforeEach
    void setUp() {
        sqsClient = mock(SqsClient.class);
        ticketAiService = mock(TicketAiService.class);
        persistenceService = mock(TicketAiAnalysisPersistenceService.class);
        visibilityManager = mock(SqsVisibilityManager.class);
        lease = mock(SqsVisibilityManager.VisibilityLease.class);
        when(visibilityManager.start(anyString(), any(UUID.class)))
                .thenReturn(lease);
        handler = new SqsTicketCreatedMessageHandler(
                sqsClient,
                sqsProperties(),
                consumerProperties(),
                new SqsTicketCreatedContract(objectMapper),
                visibilityManager,
                ticketAiService,
                persistenceService
        );
    }

    @Test
    void shouldAnalyzeThenDeleteOnlyAfterSuccessfulProcessing() throws Exception {
        TicketCreatedEvent event = event();
        Message message = message(event, 1);

        handler.handle(message);

        var ordered = inOrder(ticketAiService, lease, sqsClient);
        ordered.verify(ticketAiService).analyze(event.ticketId(), event.tenantId());
        ordered.verify(lease).verifyAcknowledgementAllowed();
        ArgumentCaptor<DeleteMessageRequest> request =
                ArgumentCaptor.forClass(DeleteMessageRequest.class);
        ordered.verify(sqsClient).deleteMessage(request.capture());
        org.junit.jupiter.api.Assertions.assertEquals(
                QUEUE_URL,
                request.getValue().queueUrl()
        );
        org.junit.jupiter.api.Assertions.assertEquals(
                "receipt-handle",
                request.getValue().receiptHandle()
        );
    }

    @Test
    void shouldDeleteDuplicateWhenAnalysisServiceReportsCompletedState()
            throws Exception {
        TicketCreatedEvent event = event();
        when(ticketAiService.analyze(event.ticketId(), event.tenantId()))
                .thenReturn(mock(TicketAiAnalysisResponse.class));

        handler.handle(message(event, 2));

        verify(sqsClient).deleteMessage(any(DeleteMessageRequest.class));
    }

    @Test
    void shouldRetainMessageWhenProcessingFailsTransiently() throws Exception {
        TicketCreatedEvent event = event();
        doThrow(new AiProviderTransientException(
                "Ollama unavailable",
                new RuntimeException("connection refused")
        )).when(ticketAiService).analyze(event.ticketId(), event.tenantId());

        assertThrows(
                AiProviderTransientException.class,
                () -> handler.handle(message(event, 1))
        );

        verify(sqsClient, never()).deleteMessage(any(DeleteMessageRequest.class));
        verify(lease).close();
    }

    @Test
    void shouldNotDeleteWhenVisibilityCanNoLongerBeGuaranteed()
            throws Exception {
        TicketCreatedEvent event = event();
        doThrow(new SqsVisibilityException("processing time budget exceeded"))
                .when(lease)
                .verifyAcknowledgementAllowed();

        assertThrows(
                SqsVisibilityException.class,
                () -> handler.handle(message(event, 1))
        );

        verify(ticketAiService).analyze(event.ticketId(), event.tenantId());
        verify(sqsClient, never()).deleteMessage(any(DeleteMessageRequest.class));
    }

    @Test
    void shouldMarkAnalysisFailedOnLastDeliveryAndKeepMessageForDlq()
            throws Exception {
        TicketCreatedEvent event = event();
        doThrow(new AiProviderTransientException(
                "Ollama unavailable",
                new RuntimeException("timeout")
        )).when(ticketAiService).analyze(event.ticketId(), event.tenantId());

        assertThrows(
                AiProviderTransientException.class,
                () -> handler.handle(message(event, 5))
        );

        verify(persistenceService).markFailed(event.ticketId(), event.tenantId());
        verify(sqsClient, never()).deleteMessage(any(DeleteMessageRequest.class));
    }

    @Test
    void shouldRejectInvalidJsonBeforeBusinessProcessing() {
        TicketCreatedEvent event = event();
        Message invalid = SqsTicketCreatedContractTest.message(
                UUID.randomUUID(),
                event,
                "not-json",
                1
        );

        assertThrows(
                SqsMessageContractException.class,
                () -> handler.handle(invalid)
        );

        verifyNoInteractions(ticketAiService);
        verify(sqsClient, never()).deleteMessage(any(DeleteMessageRequest.class));
    }

    @Test
    void shouldRejectTenantMismatchBeforeBusinessProcessing() throws Exception {
        TicketCreatedEvent bodyEvent = event();
        TicketCreatedEvent attributeEvent = new TicketCreatedEvent(
                bodyEvent.ticketId(),
                UUID.randomUUID()
        );
        Message inconsistent = SqsTicketCreatedContractTest.message(
                UUID.randomUUID(),
                attributeEvent,
                objectMapper.writeValueAsString(bodyEvent),
                1
        );

        assertThrows(
                SqsMessageContractException.class,
                () -> handler.handle(inconsistent)
        );

        verifyNoInteractions(ticketAiService);
        verify(sqsClient, never()).deleteMessage(any(DeleteMessageRequest.class));
    }

    private Message message(TicketCreatedEvent event, int receiveCount)
            throws Exception {
        return SqsTicketCreatedContractTest.message(
                UUID.randomUUID(),
                event,
                objectMapper.writeValueAsString(event),
                receiveCount
        );
    }

    private TicketCreatedEvent event() {
        return new TicketCreatedEvent(UUID.randomUUID(), UUID.randomUUID());
    }

    static SqsProperties sqsProperties() {
        return new SqsProperties(true, "us-east-1", QUEUE_URL, false);
    }

    static SqsConsumerProperties consumerProperties() {
        return new SqsConsumerProperties(
                true,
                Duration.ofSeconds(20),
                Duration.ofSeconds(120),
                Duration.ofSeconds(60),
                Duration.ofMinutes(5),
                Duration.ofSeconds(1),
                Duration.ofSeconds(30),
                Duration.ofSeconds(1),
                5
        );
    }
}
