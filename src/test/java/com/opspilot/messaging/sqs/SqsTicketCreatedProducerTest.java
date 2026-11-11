package com.opspilot.messaging.sqs;

import com.opspilot.messaging.config.OutboxDestination;
import com.opspilot.messaging.config.SqsProperties;
import com.opspilot.messaging.event.TicketCreatedEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import software.amazon.awssdk.awscore.exception.AwsErrorDetails;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.SendMessageRequest;
import software.amazon.awssdk.services.sqs.model.SendMessageResponse;
import software.amazon.awssdk.services.sqs.model.SqsException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.UUID;

import static com.opspilot.messaging.sqs.SqsPublicationException.FailureType.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class SqsTicketCreatedProducerTest {

    private static final String QUEUE_URL =
            "https://sqs.us-east-1.amazonaws.com/123456789012/opspilot-ticket-created";

    private SqsClient sqsClient;
    private SqsTicketCreatedProducer producer;

    @BeforeEach
    void setUp() {
        sqsClient = mock(SqsClient.class);
        producer = new SqsTicketCreatedProducer(
                sqsClient,
                new SqsProperties(true, "us-east-1", QUEUE_URL, false),
                new ObjectMapper()
        );
    }

    @Test
    void shouldBuildTraceableRequestAndPublishToConfiguredQueue() throws Exception {
        UUID eventId = UUID.randomUUID();
        TicketCreatedEvent event = new TicketCreatedEvent(
                UUID.randomUUID(),
                UUID.randomUUID()
        );
        when(sqsClient.sendMessage(any(SendMessageRequest.class)))
                .thenReturn(SendMessageResponse.builder()
                        .messageId("sqs-message-id")
                        .build());

        producer.publish(eventId, event);

        ArgumentCaptor<SendMessageRequest> captor =
                ArgumentCaptor.forClass(SendMessageRequest.class);
        verify(sqsClient).sendMessage(captor.capture());
        SendMessageRequest request = captor.getValue();
        assertEquals(OutboxDestination.SQS, producer.destination());
        assertEquals(QUEUE_URL, request.queueUrl());

        JsonNode body = new ObjectMapper().readTree(request.messageBody());
        assertEquals(event.ticketId().toString(), body.get("ticketId").asText());
        assertEquals(event.tenantId().toString(), body.get("tenantId").asText());

        assertEquals(
                eventId.toString(),
                request.messageAttributes().get("eventId").stringValue()
        );
        assertEquals(
                "TICKET_CREATED",
                request.messageAttributes().get("eventType").stringValue()
        );
        assertEquals(
                event.tenantId().toString(),
                request.messageAttributes().get("tenantId").stringValue()
        );
        assertEquals(
                event.ticketId().toString(),
                request.messageAttributes().get("aggregateId").stringValue()
        );
        request.messageAttributes().values().forEach(attribute ->
                assertEquals("String", attribute.dataType())
        );
        assertEquals(4, request.messageAttributes().size());
    }

    @Test
    void shouldRejectResponseWithoutSqsConfirmation() {
        when(sqsClient.sendMessage(any(SendMessageRequest.class)))
                .thenReturn(SendMessageResponse.builder().build());

        SqsPublicationException failure = assertThrows(
                SqsPublicationException.class,
                () -> producer.publish(UUID.randomUUID(), event())
        );

        assertEquals(CONFIRMATION, failure.getFailureType());
    }

    @Test
    void shouldClassifyAuthorizationFailureWithoutLeakingServiceDetails() {
        SqsException denied = (SqsException) SqsException.builder()
                .statusCode(403)
                .message("sensitive service detail")
                .awsErrorDetails(AwsErrorDetails.builder()
                        .errorCode("AccessDenied")
                        .errorMessage("sensitive service detail")
                        .build())
                .build();
        when(sqsClient.sendMessage(any(SendMessageRequest.class)))
                .thenThrow(denied);

        SqsPublicationException failure = assertThrows(
                SqsPublicationException.class,
                () -> producer.publish(UUID.randomUUID(), event())
        );

        assertEquals(AUTHORIZATION, failure.getFailureType());
        assertEquals(403, failure.getStatusCode());
        assertEquals("AccessDenied", failure.getAwsErrorCode());
        assertFalse(failure.getMessage().contains("sensitive"));
        assertNull(failure.getCause());
    }

    @Test
    void shouldDistinguishExpiredCredentialsFromConnectivityFailure() {
        when(sqsClient.sendMessage(any(SendMessageRequest.class)))
                .thenThrow(SdkClientException.create(
                        "Unable to load credentials from profile"
                ));
        assertEquals(
                AUTHENTICATION,
                assertThrows(
                        SqsPublicationException.class,
                        () -> producer.publish(UUID.randomUUID(), event())
                ).getFailureType()
        );

        reset(sqsClient);
        when(sqsClient.sendMessage(any(SendMessageRequest.class)))
                .thenThrow(SdkClientException.create(
                        "Unable to execute HTTP request"
                ));
        assertEquals(
                CONNECTIVITY,
                assertThrows(
                        SqsPublicationException.class,
                        () -> producer.publish(UUID.randomUUID(), event())
                ).getFailureType()
        );
    }

    @Test
    void shouldRejectMissingQueueUrlWithoutCallingAws() {
        SqsTicketCreatedProducer missingUrlProducer = new SqsTicketCreatedProducer(
                sqsClient,
                new SqsProperties(true, "us-east-1", "", false),
                new ObjectMapper()
        );

        SqsPublicationException failure = assertThrows(
                SqsPublicationException.class,
                () -> missingUrlProducer.publish(UUID.randomUUID(), event())
        );

        assertEquals(CONFIGURATION, failure.getFailureType());
        verifyNoInteractions(sqsClient);
    }

    private TicketCreatedEvent event() {
        return new TicketCreatedEvent(UUID.randomUUID(), UUID.randomUUID());
    }
    @Test
    void shouldClassifySendTimeoutWithoutConfirmingPublication() {
        when(sqsClient.sendMessage(any(SendMessageRequest.class)))
                .thenThrow(software.amazon.awssdk.core.exception.ApiCallTimeoutException.create(15_000L));
        SqsPublicationException failure = assertThrows(SqsPublicationException.class,
                () -> producer.publish(UUID.randomUUID(), new TicketCreatedEvent(UUID.randomUUID(), UUID.randomUUID())));
        assertEquals(CONNECTIVITY, failure.getFailureType());
    }

}
