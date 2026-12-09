package com.opspilot.messaging.sqs;

import com.opspilot.messaging.config.OutboxDestination;
import com.opspilot.messaging.config.SqsProperties;
import com.opspilot.messaging.config.SqsTimeouts;
import com.opspilot.messaging.event.TicketCreatedEvent;
import com.opspilot.messaging.producer.OutboxEventPublisher;
import com.opspilot.model.OutboxEvent;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.MessageAttributeValue;
import software.amazon.awssdk.services.sqs.model.SendMessageRequest;
import software.amazon.awssdk.services.sqs.model.SendMessageResponse;
import software.amazon.awssdk.services.sqs.model.SqsException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static com.opspilot.messaging.sqs.SqsPublicationException.FailureType.*;

@Slf4j
@Component
@ConditionalOnProperty(
        prefix = "opspilot.aws.sqs",
        name = "enabled",
        havingValue = "true"
)
public class SqsTicketCreatedProducer implements OutboxEventPublisher {

    private static final String STRING_DATA_TYPE = "String";
    private static final Set<String> AUTHENTICATION_ERROR_CODES = Set.of(
            "InvalidSecurity",
            "ExpiredToken",
            "InvalidClientTokenId",
            "UnrecognizedClientException"
    );
    private static final Set<String> AUTHORIZATION_ERROR_CODES = Set.of(
            "AccessDenied",
            "AccessDeniedException",
            "UnauthorizedOperation"
    );
    private static final Set<String> CONFIGURATION_ERROR_CODES = Set.of(
            "InvalidAddress",
            "QueueDoesNotExist",
            "AWS.SimpleQueueService.NonExistentQueue"
    );

    private final SqsClient sqsClient;
    private final SqsProperties properties;
    private final ObjectMapper objectMapper;

    public SqsTicketCreatedProducer(
            SqsClient sqsClient,
            SqsProperties properties,
            ObjectMapper objectMapper
    ) {
        this.sqsClient = sqsClient;
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    @Override
    public OutboxDestination destination() {
        return OutboxDestination.SQS;
    }

    /** Only {@code TicketCreated} is routed to SQS; other types fail and stay pending. */
    @Override
    public void publish(OutboxEvent event) {
        publish(event.getId(), event.toTicketCreatedEvent());
    }

    public void publish(UUID outboxEventId, TicketCreatedEvent event) {
        SendMessageRequest request = request(outboxEventId, event);

        try {
            SendMessageResponse response = sqsClient.sendMessage(request);
            if (response == null || !hasText(response.messageId())) {
                throw failure(outboxEventId, CONFIRMATION, null, null);
            }
            log.info(
                    "SQS accepted outbox event. eventId={}, type={}, sqsMessageId={}",
                    outboxEventId,
                    OutboxEvent.TICKET_CREATED,
                    response.messageId()
            );
        } catch (SqsException exception) {
            SqsPublicationException classified = serviceFailure(exception);
            logFailure(outboxEventId, classified);
            throw classified;
        } catch (SdkClientException exception) {
            SqsPublicationException classified = clientFailure(exception);
            logFailure(outboxEventId, classified);
            throw classified;
        }
    }

    private SendMessageRequest request(
            UUID outboxEventId,
            TicketCreatedEvent event
    ) {
        if (!hasText(properties.queueUrl())) {
            throw failure(outboxEventId, CONFIGURATION, null, null);
        }
        try {
            return SendMessageRequest.builder()
                    .queueUrl(properties.queueUrl())
                    .overrideConfiguration(SqsTimeouts.SEND.override())
                    .messageBody(objectMapper.writeValueAsString(event))
                    .messageAttributes(Map.of(
                            "eventId", attribute(outboxEventId.toString()),
                            "eventType", attribute(OutboxEvent.TICKET_CREATED),
                            "tenantId", attribute(event.tenantId().toString()),
                            "aggregateId", attribute(event.ticketId().toString())
                    ))
                    .build();
        } catch (JacksonException exception) {
            throw failure(outboxEventId, SERIALIZATION, null, null);
        } catch (IllegalArgumentException exception) {
            throw failure(outboxEventId, CONFIGURATION, null, null);
        }
    }

    private MessageAttributeValue attribute(String value) {
        return MessageAttributeValue.builder()
                .dataType(STRING_DATA_TYPE)
                .stringValue(value)
                .build();
    }

    private SqsPublicationException serviceFailure(SqsException exception) {
        int statusCode = exception.statusCode();
        String errorCode = safeErrorCode(exception.awsErrorDetails() == null
                ? null
                : exception.awsErrorDetails().errorCode());

        if (statusCode == 401 || AUTHENTICATION_ERROR_CODES.contains(errorCode)) {
            return new SqsPublicationException(
                    AUTHENTICATION,
                    statusCode,
                    errorCode
            );
        }
        if (statusCode == 403 || AUTHORIZATION_ERROR_CODES.contains(errorCode)) {
            return new SqsPublicationException(AUTHORIZATION, statusCode, errorCode);
        }
        if (CONFIGURATION_ERROR_CODES.contains(errorCode)) {
            return new SqsPublicationException(CONFIGURATION, statusCode, errorCode);
        }
        return new SqsPublicationException(SERVICE, statusCode, errorCode);
    }

    private SqsPublicationException clientFailure(SdkClientException exception) {
        String message = exception.getMessage() == null
                ? ""
                : exception.getMessage().toLowerCase(Locale.ROOT);
        boolean credentialFailure = message.contains("credential")
                || message.contains("profile")
                || message.contains("login_session")
                || message.contains("reauthenticate")
                || message.contains("session has expired");
        return new SqsPublicationException(
                credentialFailure ? AUTHENTICATION : CONNECTIVITY,
                null,
                null
        );
    }

    private SqsPublicationException failure(
            UUID eventId,
            SqsPublicationException.FailureType type,
            Integer statusCode,
            String errorCode
    ) {
        SqsPublicationException exception = new SqsPublicationException(
                type,
                statusCode,
                errorCode
        );
        logFailure(eventId, exception);
        return exception;
    }

    private void logFailure(UUID eventId, SqsPublicationException exception) {
        log.warn(
                "SQS publication failed. eventId={}, failureType={}, statusCode={}, "
                        + "awsErrorCode={}",
                eventId,
                exception.getFailureType(),
                exception.getStatusCode(),
                exception.getAwsErrorCode()
        );
    }

    private String safeErrorCode(String errorCode) {
        if (!hasText(errorCode) || !errorCode.matches("[A-Za-z0-9._-]{1,100}")) {
            return "Unknown";
        }
        return errorCode;
    }

    private boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
