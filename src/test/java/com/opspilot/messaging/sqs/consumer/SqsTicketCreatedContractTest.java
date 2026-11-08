package com.opspilot.messaging.sqs.consumer;

import com.opspilot.messaging.event.TicketCreatedEvent;
import org.junit.jupiter.api.Test;
import software.amazon.awssdk.services.sqs.model.Message;
import software.amazon.awssdk.services.sqs.model.MessageAttributeValue;
import software.amazon.awssdk.services.sqs.model.MessageSystemAttributeName;
import tools.jackson.databind.ObjectMapper;

import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class SqsTicketCreatedContractTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final SqsTicketCreatedContract contract =
            new SqsTicketCreatedContract(objectMapper);

    @Test
    void shouldDeserializeAndValidateProducerContract() throws Exception {
        UUID eventId = UUID.randomUUID();
        TicketCreatedEvent event = new TicketCreatedEvent(
                UUID.randomUUID(),
                UUID.randomUUID()
        );

        SqsTicketCreatedContract.ParsedMessage parsed = contract.parse(
                message(eventId, event, objectMapper.writeValueAsString(event), 2)
        );

        assertEquals(eventId, parsed.eventId());
        assertEquals(event, parsed.event());
        assertEquals(2, parsed.receiveCount());
        assertEquals("receipt-handle", parsed.receiptHandle());
    }

    @Test
    void shouldRejectInvalidJson() {
        TicketCreatedEvent event = new TicketCreatedEvent(
                UUID.randomUUID(),
                UUID.randomUUID()
        );

        SqsMessageContractException failure = assertThrows(
                SqsMessageContractException.class,
                () -> contract.parse(message(
                        UUID.randomUUID(),
                        event,
                        "{invalid-json",
                        1
                ))
        );

        assertEquals(
                "Invalid TicketCreated SQS message: body is not valid JSON",
                failure.getMessage()
        );
    }

    @Test
    void shouldRejectTenantMismatchBetweenBodyAndAttributes() throws Exception {
        TicketCreatedEvent event = new TicketCreatedEvent(
                UUID.randomUUID(),
                UUID.randomUUID()
        );
        Message message = message(
                UUID.randomUUID(),
                event,
                objectMapper.writeValueAsString(event),
                1
        ).toBuilder()
                .messageAttributes(Map.of(
                        "eventId", attribute(UUID.randomUUID().toString()),
                        "eventType", attribute("TICKET_CREATED"),
                        "tenantId", attribute(UUID.randomUUID().toString()),
                        "aggregateId", attribute(event.ticketId().toString())
                ))
                .build();

        assertThrows(
                SqsMessageContractException.class,
                () -> contract.parse(message)
        );
    }

    static Message message(
            UUID eventId,
            TicketCreatedEvent event,
            String body,
            int receiveCount
    ) {
        return Message.builder()
                .messageId("sqs-message-id")
                .receiptHandle("receipt-handle")
                .body(body)
                .messageAttributes(Map.of(
                        "eventId", attribute(eventId.toString()),
                        "eventType", attribute("TICKET_CREATED"),
                        "tenantId", attribute(event.tenantId().toString()),
                        "aggregateId", attribute(event.ticketId().toString())
                ))
                .attributes(Map.of(
                        MessageSystemAttributeName.APPROXIMATE_RECEIVE_COUNT,
                        Integer.toString(receiveCount)
                ))
                .build();
    }

    private static MessageAttributeValue attribute(String value) {
        return MessageAttributeValue.builder()
                .dataType("String")
                .stringValue(value)
                .build();
    }
}
