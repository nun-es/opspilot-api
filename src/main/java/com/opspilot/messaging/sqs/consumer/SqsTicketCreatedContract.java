package com.opspilot.messaging.sqs.consumer;

import com.opspilot.messaging.event.TicketCreatedEvent;
import com.opspilot.model.OutboxEvent;
import software.amazon.awssdk.services.sqs.model.Message;
import software.amazon.awssdk.services.sqs.model.MessageAttributeValue;
import software.amazon.awssdk.services.sqs.model.MessageSystemAttributeName;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

import java.util.Map;
import java.util.UUID;

public class SqsTicketCreatedContract {

    private final ObjectMapper objectMapper;

    public SqsTicketCreatedContract(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public ParsedMessage parse(Message message) {
        requireText(message.messageId(), "missing SQS messageId");
        requireText(message.receiptHandle(), "missing receipt handle");

        TicketCreatedEvent event = body(message.body());
        UUID eventId = uuid(attribute(message.messageAttributes(), "eventId"), "eventId");
        String eventType = attribute(message.messageAttributes(), "eventType");
        UUID tenantId = uuid(attribute(message.messageAttributes(), "tenantId"), "tenantId");
        UUID aggregateId = uuid(
                attribute(message.messageAttributes(), "aggregateId"),
                "aggregateId"
        );

        if (!OutboxEvent.TICKET_CREATED.equals(eventType)) {
            throw new SqsMessageContractException("unsupported eventType");
        }
        if (!tenantId.equals(event.tenantId())) {
            throw new SqsMessageContractException("tenantId does not match body");
        }
        if (!aggregateId.equals(event.ticketId())) {
            throw new SqsMessageContractException("aggregateId does not match body");
        }

        return new ParsedMessage(
                eventId,
                event,
                receiveCount(message),
                message.receiptHandle(),
                message.messageId()
        );
    }

    private TicketCreatedEvent body(String body) {
        requireText(body, "missing body");
        try {
            TicketCreatedEvent event = objectMapper.readValue(
                    body,
                    TicketCreatedEvent.class
            );
            if (event == null || event.ticketId() == null || event.tenantId() == null) {
                throw new SqsMessageContractException(
                        "body must contain ticketId and tenantId"
                );
            }
            return event;
        } catch (JacksonException exception) {
            throw new SqsMessageContractException("body is not valid JSON");
        }
    }

    private String attribute(
            Map<String, MessageAttributeValue> attributes,
            String name
    ) {
        MessageAttributeValue attribute = attributes.get(name);
        String value = attribute == null ? null : attribute.stringValue();
        requireText(value, "missing " + name + " attribute");
        return value;
    }

    private UUID uuid(String value, String name) {
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException exception) {
            throw new SqsMessageContractException(name + " is not a UUID");
        }
    }

    private int receiveCount(Message message) {
        String value = message.attributes().get(
                MessageSystemAttributeName.APPROXIMATE_RECEIVE_COUNT
        );
        if (value == null) {
            return 1;
        }
        try {
            int count = Integer.parseInt(value);
            if (count < 1) {
                throw new NumberFormatException("not positive");
            }
            return count;
        } catch (NumberFormatException exception) {
            throw new SqsMessageContractException(
                    "ApproximateReceiveCount is invalid"
            );
        }
    }

    private void requireText(String value, String reason) {
        if (value == null || value.isBlank()) {
            throw new SqsMessageContractException(reason);
        }
    }

    public record ParsedMessage(
            UUID eventId,
            TicketCreatedEvent event,
            int receiveCount,
            String receiptHandle,
            String sqsMessageId
    ) {
    }
}
