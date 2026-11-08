package com.opspilot.messaging.sqs.consumer;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.MessageSystemAttributeName;
import software.amazon.awssdk.services.sqs.model.ReceiveMessageRequest;
import software.amazon.awssdk.services.sqs.model.ReceiveMessageResponse;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class SqsTicketCreatedConsumerTest {

    @Test
    void shouldLongPollWithConcurrencyOneAndStopSafely() {
        SqsClient sqsClient = mock(SqsClient.class);
        SqsTicketCreatedMessageHandler handler = mock(
                SqsTicketCreatedMessageHandler.class
        );
        when(sqsClient.receiveMessage(any(ReceiveMessageRequest.class)))
                .thenReturn(ReceiveMessageResponse.builder().build());
        SqsTicketCreatedConsumer consumer = new SqsTicketCreatedConsumer(
                sqsClient,
                SqsTicketCreatedMessageHandlerTest.sqsProperties(),
                SqsTicketCreatedMessageHandlerTest.consumerProperties(),
                handler
        );

        consumer.start();

        ArgumentCaptor<ReceiveMessageRequest> request =
                ArgumentCaptor.forClass(ReceiveMessageRequest.class);
        verify(sqsClient, timeout(1_000).atLeastOnce())
                .receiveMessage(request.capture());
        assertTrue(consumer.isRunning());
        assertEquals(20, request.getValue().waitTimeSeconds());
        assertEquals(120, request.getValue().visibilityTimeout());
        assertEquals(1, request.getValue().maxNumberOfMessages());
        assertTrue(request.getValue().messageAttributeNames().contains("All"));
        assertTrue(request.getValue().messageSystemAttributeNames().contains(
                MessageSystemAttributeName.APPROXIMATE_RECEIVE_COUNT
        ));

        consumer.stop();

        assertFalse(consumer.isRunning());
    }
}
