package com.opspilot.messaging.sqs;

import com.opspilot.messaging.config.SqsProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import software.amazon.awssdk.awscore.exception.AwsErrorDetails;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.GetQueueAttributesRequest;
import software.amazon.awssdk.services.sqs.model.GetQueueAttributesResponse;
import software.amazon.awssdk.services.sqs.model.QueueAttributeName;
import software.amazon.awssdk.services.sqs.model.SqsException;

import java.util.Map;

import static com.opspilot.messaging.sqs.SqsAccessVerificationException.FailureType.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class SqsAccessVerifierTest {

    private static final String QUEUE_URL =
            "https://sqs.us-east-1.amazonaws.com/123456789012/opspilot-ticket-created";

    private SqsClient sqsClient;
    private SqsAccessVerifier verifier;

    @BeforeEach
    void setUp() {
        sqsClient = mock(SqsClient.class);
        verifier = new SqsAccessVerifier(
                sqsClient,
                new SqsProperties(true, "us-east-1", QUEUE_URL, false)
        );
    }

    @Test
    void shouldReadOnlyNonSensitiveQueueAttributes() {
        when(sqsClient.getQueueAttributes(any(GetQueueAttributesRequest.class)))
                .thenReturn(GetQueueAttributesResponse.builder()
                        .attributes(Map.of(
                                QueueAttributeName.VISIBILITY_TIMEOUT, "120",
                                QueueAttributeName.RECEIVE_MESSAGE_WAIT_TIME_SECONDS, "20",
                                QueueAttributeName.SQS_MANAGED_SSE_ENABLED, "true",
                                QueueAttributeName.REDRIVE_POLICY, "{redacted-test-policy}"
                        ))
                        .build());

        SqsAccessVerifier.VerificationResult result = verifier.verify();

        assertEquals("opspilot-ticket-created", result.queueName());
        assertEquals(120, result.visibilityTimeoutSeconds());
        assertEquals(20, result.receiveMessageWaitTimeSeconds());
        assertTrue(result.serverSideEncryptionEnabled());
        assertTrue(result.deadLetterQueueConfigured());

        ArgumentCaptor<GetQueueAttributesRequest> captor =
                ArgumentCaptor.forClass(GetQueueAttributesRequest.class);
        verify(sqsClient).getQueueAttributes(captor.capture());
        assertEquals(QUEUE_URL, captor.getValue().queueUrl());
        assertEquals(4, captor.getValue().attributeNames().size());
        verifyNoMoreInteractions(sqsClient);
    }

    @Test
    void shouldClassifyAccessDeniedWithoutExposingServiceMessage() {
        SqsException denied = (SqsException) SqsException.builder()
                .statusCode(403)
                .message("sensitive service detail")
                .awsErrorDetails(AwsErrorDetails.builder()
                        .errorCode("AccessDenied")
                        .errorMessage("sensitive service detail")
                        .build())
                .build();
        when(sqsClient.getQueueAttributes(any(GetQueueAttributesRequest.class)))
                .thenThrow(denied);

        SqsAccessVerificationException failure = assertThrows(
                SqsAccessVerificationException.class,
                verifier::verify
        );

        assertEquals(AUTHORIZATION, failure.getFailureType());
        assertEquals(403, failure.getStatusCode());
        assertEquals("AccessDenied", failure.getAwsErrorCode());
        assertFalse(failure.getMessage().contains("sensitive"));
        assertNull(failure.getCause());
    }

    @Test
    void shouldDistinguishExpiredCredentialsFromConnectivityFailure() {
        when(sqsClient.getQueueAttributes(any(GetQueueAttributesRequest.class)))
                .thenThrow(SdkClientException.create("Unable to load credentials from profile"));
        assertEquals(
                AUTHENTICATION,
                assertThrows(SqsAccessVerificationException.class, verifier::verify)
                        .getFailureType()
        );

        reset(sqsClient);
        when(sqsClient.getQueueAttributes(any(GetQueueAttributesRequest.class)))
                .thenThrow(SdkClientException.create("Unable to execute HTTP request"));
        assertEquals(
                CONNECTIVITY,
                assertThrows(SqsAccessVerificationException.class, verifier::verify)
                        .getFailureType()
        );
    }

    @Test
    void shouldRejectMissingQueueUrlWithoutCallingAws() {
        SqsAccessVerifier missingUrlVerifier = new SqsAccessVerifier(
                sqsClient,
                new SqsProperties(true, "us-east-1", "", false)
        );

        SqsAccessVerificationException failure = assertThrows(
                SqsAccessVerificationException.class,
                missingUrlVerifier::verify
        );

        assertEquals(CONFIGURATION, failure.getFailureType());
        verifyNoInteractions(sqsClient);
    }
}
