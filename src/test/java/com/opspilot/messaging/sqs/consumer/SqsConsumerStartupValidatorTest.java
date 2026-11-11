package com.opspilot.messaging.sqs.consumer;

import com.opspilot.messaging.config.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.*;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.util.Map;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class SqsConsumerStartupValidatorTest {
    private final SqsClient client = mock(SqsClient.class);
    private final SqsProperties sqs = SqsTicketCreatedMessageHandlerTest.sqsProperties();
    private final SqsConsumerProperties consumer = SqsTicketCreatedMessageHandlerTest.consumerProperties();

    private void policy(String policy) {
        when(client.getQueueAttributes(any(GetQueueAttributesRequest.class)))
                .thenReturn(GetQueueAttributesResponse.builder().attributes(policy == null ? Map.of()
                        : Map.of(QueueAttributeName.REDRIVE_POLICY, policy)).build());
    }

    private void validate() {
        SqsConsumerStartupValidator.validate(client, sqs, consumer, Duration.ofMinutes(6), new ObjectMapper());
    }

    @Test
    void acceptsMatchingPolicyUsingOnlyMainQueueAttributes() {
        policy("{\"deadLetterTargetArn\":\"arn:aws:sqs:us-east-1:123456789012:ticket-dlq\",\"maxReceiveCount\":\"5\"}");
        assertThatCode(this::validate).doesNotThrowAnyException();
        var captor = org.mockito.ArgumentCaptor.forClass(GetQueueAttributesRequest.class);
        verify(client).getQueueAttributes(captor.capture());
        assertThat(captor.getValue().attributeNames()).containsExactly(QueueAttributeName.REDRIVE_POLICY);
        assertThat(captor.getValue().overrideConfiguration().orElseThrow().apiCallTimeout()).contains(Duration.ofSeconds(15));
        verifyNoMoreInteractions(client);
    }

    @Test
    void rejectsMismatchedReceiveLimit() {
        policy("{\"deadLetterTargetArn\":\"arn:aws:sqs:us-east-1:123456789012:ticket-dlq\",\"maxReceiveCount\":\"3\"}");
        assertThatThrownBy(this::validate).hasMessageContaining("maxReceiveCount=3").hasMessageContaining("dlq-max-receive-count=5");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"broken-json", "{}",
            "{\"deadLetterTargetArn\":\"not-an-arn\",\"maxReceiveCount\":5}",
            "{\"deadLetterTargetArn\":\"arn:aws:sqs:eu-west-1:123456789012:dlq\",\"maxReceiveCount\":5}",
            "{\"deadLetterTargetArn\":\"arn:aws:sqs:us-east-1:999999999999:dlq\",\"maxReceiveCount\":5}",
            "{\"deadLetterTargetArn\":\"arn:aws:sqs:us-east-1:123456789012:opspilot-ticket-created\",\"maxReceiveCount\":5}",
            "{\"deadLetterTargetArn\":\"arn:aws:sqs:us-east-1:123456789012:dlq\",\"maxReceiveCount\":0}"})
    void rejectsAbsentOrIncorrectPolicy(String value) {
        policy(value);
        assertThatThrownBy(this::validate).isInstanceOf(IllegalStateException.class).hasMessageContaining("valid RedrivePolicy");
    }

    @Test
    void rejectsLeaseShorterThanVisibilityBudget() {
        assertThatThrownBy(() -> SqsConsumerStartupValidator.validate(client, sqs, consumer,
                Duration.ofMinutes(4), new ObjectMapper())).hasMessageContaining("lease must exceed");
        verifyNoInteractions(client);
    }

    @Test
    void rejectsRetryWindowThatCannotRecoverAbandonedClaim() {
        assertThatThrownBy(() -> SqsConsumerStartupValidator.validate(client, sqs, consumer,
                Duration.ofMinutes(9), new ObjectMapper())).hasMessageContaining("retry window");
        verifyNoInteractions(client);
    }

    @Test
    void rejectsInsufficientRenewalMargin() {
        var properties = new SqsConsumerProperties(true, Duration.ofSeconds(20), Duration.ofSeconds(120),
                Duration.ofSeconds(115), Duration.ofMinutes(5), Duration.ofSeconds(1),
                Duration.ofSeconds(30), Duration.ofSeconds(5), 5);
        assertThatThrownBy(() -> SqsConsumerStartupValidator.validate(client, sqs, properties,
                Duration.ofMinutes(6), new ObjectMapper())).hasMessageContaining("10s API budget");
        verifyNoInteractions(client);
    }

    @Test
    void failsClosedWithoutLeakingSdkDetails() {
        when(client.getQueueAttributes(any(GetQueueAttributesRequest.class)))
                .thenThrow(new IllegalStateException("sensitive-response"));
        assertThatThrownBy(this::validate).hasMessageContaining("Cannot validate SQS RedrivePolicy")
                .hasMessageNotContaining("sensitive-response").hasNoCause();
    }
}
