package com.opspilot.messaging.sqs;

import com.opspilot.messaging.config.SqsProperties;
import com.opspilot.messaging.config.SqsTimeouts;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.GetQueueAttributesRequest;
import software.amazon.awssdk.services.sqs.model.GetQueueAttributesResponse;
import software.amazon.awssdk.services.sqs.model.QueueAttributeName;
import software.amazon.awssdk.services.sqs.model.SqsException;

import java.net.URI;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import static com.opspilot.messaging.sqs.SqsAccessVerificationException.FailureType.*;

public class SqsAccessVerifier {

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

    public SqsAccessVerifier(SqsClient sqsClient, SqsProperties properties) {
        this.sqsClient = sqsClient;
        this.properties = properties;
    }

    public VerificationResult verify() {
        String queueUrl = properties.queueUrl();
        String queueName = queueName(queueUrl);

        GetQueueAttributesRequest request = GetQueueAttributesRequest.builder()
                .queueUrl(queueUrl)
                .overrideConfiguration(SqsTimeouts.ATTRIBUTES.override())
                .attributeNames(
                        QueueAttributeName.VISIBILITY_TIMEOUT,
                        QueueAttributeName.RECEIVE_MESSAGE_WAIT_TIME_SECONDS,
                        QueueAttributeName.SQS_MANAGED_SSE_ENABLED,
                        QueueAttributeName.REDRIVE_POLICY
                )
                .build();

        try {
            GetQueueAttributesResponse response = sqsClient.getQueueAttributes(request);
            Map<QueueAttributeName, String> attributes = response.attributes();
            return new VerificationResult(
                    queueName,
                    integerAttribute(attributes, QueueAttributeName.VISIBILITY_TIMEOUT),
                    integerAttribute(attributes, QueueAttributeName.RECEIVE_MESSAGE_WAIT_TIME_SECONDS),
                    Boolean.parseBoolean(attributes.get(QueueAttributeName.SQS_MANAGED_SSE_ENABLED)),
                    hasText(attributes.get(QueueAttributeName.REDRIVE_POLICY))
            );
        } catch (SqsException exception) {
            throw serviceFailure(exception);
        } catch (SdkClientException exception) {
            throw clientFailure(exception);
        } catch (IllegalArgumentException exception) {
            throw new SqsAccessVerificationException(CONFIGURATION, null, null);
        }
    }

    private String queueName(String queueUrl) {
        if (!hasText(queueUrl)) {
            throw new SqsAccessVerificationException(CONFIGURATION, null, null);
        }
        try {
            URI uri = URI.create(queueUrl);
            String path = uri.getPath();
            if (!uri.isAbsolute() || !hasText(uri.getHost()) || !hasText(path)) {
                throw new IllegalArgumentException("Queue URL must be absolute");
            }
            int lastSlash = path.lastIndexOf('/');
            String name = path.substring(lastSlash + 1);
            if (!hasText(name)) {
                throw new IllegalArgumentException("Queue URL must contain a queue name");
            }
            return name;
        } catch (IllegalArgumentException exception) {
            throw new SqsAccessVerificationException(CONFIGURATION, null, null);
        }
    }

    private int integerAttribute(
            Map<QueueAttributeName, String> attributes,
            QueueAttributeName name
    ) {
        try {
            return Integer.parseInt(attributes.get(name));
        } catch (NumberFormatException | NullPointerException exception) {
            throw new SqsAccessVerificationException(SERVICE, null, null);
        }
    }

    private SqsAccessVerificationException serviceFailure(SqsException exception) {
        int statusCode = exception.statusCode();
        String errorCode = safeErrorCode(exception.awsErrorDetails() == null
                ? null
                : exception.awsErrorDetails().errorCode());

        if (statusCode == 401 || AUTHENTICATION_ERROR_CODES.contains(errorCode)) {
            return new SqsAccessVerificationException(AUTHENTICATION, statusCode, errorCode);
        }
        if (statusCode == 403 || AUTHORIZATION_ERROR_CODES.contains(errorCode)) {
            return new SqsAccessVerificationException(AUTHORIZATION, statusCode, errorCode);
        }
        if (CONFIGURATION_ERROR_CODES.contains(errorCode)) {
            return new SqsAccessVerificationException(CONFIGURATION, statusCode, errorCode);
        }
        return new SqsAccessVerificationException(SERVICE, statusCode, errorCode);
    }

    private SqsAccessVerificationException clientFailure(SdkClientException exception) {
        String message = exception.getMessage() == null
                ? ""
                : exception.getMessage().toLowerCase(Locale.ROOT);
        boolean credentialFailure = message.contains("credential")
                || message.contains("profile")
                || message.contains("login_session")
                || message.contains("reauthenticate")
                || message.contains("session has expired");
        return new SqsAccessVerificationException(
                credentialFailure ? AUTHENTICATION : CONNECTIVITY,
                null,
                null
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

    public record VerificationResult(
            String queueName,
            int visibilityTimeoutSeconds,
            int receiveMessageWaitTimeSeconds,
            boolean serverSideEncryptionEnabled,
            boolean deadLetterQueueConfigured
    ) {
    }
}
