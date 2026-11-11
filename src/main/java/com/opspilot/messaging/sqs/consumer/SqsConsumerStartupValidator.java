package com.opspilot.messaging.sqs.consumer;

import com.opspilot.messaging.config.SqsConsumerProperties;
import com.opspilot.messaging.config.SqsProperties;
import com.opspilot.messaging.config.SqsQueueConfiguration;
import com.opspilot.messaging.config.SqsTimeouts;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.GetQueueAttributesRequest;
import software.amazon.awssdk.services.sqs.model.QueueAttributeName;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;

/** Read-only validation of the main queue; never provisions or modifies AWS resources. */
public final class SqsConsumerStartupValidator {
    private SqsConsumerStartupValidator() {
    }

    public static void validate(SqsClient client, SqsProperties sqs,
                                SqsConsumerProperties consumer, Duration processingLease,
                                ObjectMapper mapper) {
        if (!sqs.enabled()) {
            throw new IllegalStateException("SQS consumer requires opspilot.aws.sqs.enabled=true");
        }
        var queue = SqsQueueConfiguration.requireStandardQueue(sqs);
        if (processingLease.compareTo(consumer.maxProcessingDuration()) <= 0) {
            throw new IllegalStateException("AI processing lease must exceed SQS max-processing-duration");
        }
        if (consumer.visibilityExtensionInterval().plus(SqsTimeouts.VISIBILITY.total())
                .compareTo(consumer.visibilityTimeout()) >= 0) {
            throw new IllegalStateException("SQS visibility timeout must exceed extension interval plus its 10s API budget");
        }
        if (consumer.visibilityTimeout().multipliedBy(consumer.dlqMaxReceiveCount() - 1L)
                .compareTo(processingLease) <= 0) {
            throw new IllegalStateException("SQS retry window must exceed AI processing lease to recover abandoned claims");
        }

        String policy;
        try {
            policy = client.getQueueAttributes(GetQueueAttributesRequest.builder()
                    .queueUrl(sqs.queueUrl())
                    .attributeNames(QueueAttributeName.REDRIVE_POLICY)
                    .overrideConfiguration(SqsTimeouts.ATTRIBUTES.override())
                    .build()).attributes().get(QueueAttributeName.REDRIVE_POLICY);
        } catch (RuntimeException failure) {
            // Do not expose SDK response bodies, credentials or queue URLs.
            throw new IllegalStateException("Cannot validate SQS RedrivePolicy: check connectivity, credentials and sqs:GetQueueAttributes");
        }
        try {
            if (policy == null || policy.isBlank()) {
                throw new IllegalArgumentException();
            }
            var json = mapper.readTree(policy);
            var countNode = json.get("maxReceiveCount");
            var arnNode = json.get("deadLetterTargetArn");
            if (countNode == null || arnNode == null || !arnNode.isString()
                    || !countNode.asString().matches("[1-9][0-9]*")) {
                throw new IllegalArgumentException();
            }
            int count = Integer.parseInt(countNode.asString());
            String arn = arnNode.asString();
            String account = queue.getPath().split("/")[1];
            String partition = sqs.region().startsWith("cn-") ? "aws-cn"
                    : sqs.region().startsWith("us-gov-") ? "aws-us-gov" : "aws";
            String prefix = "arn:" + partition + ":sqs:" + sqs.region() + ":" + account + ":";
            if (!arn.startsWith(prefix)
                    || !arn.substring(prefix.length()).matches("[A-Za-z0-9_-]{1,80}")
                    || arn.substring(prefix.length()).equals(queue.getPath().split("/")[2])) {
                throw new IllegalArgumentException();
            }
            if (count != consumer.dlqMaxReceiveCount()) {
                throw new IllegalStateException("SQS RedrivePolicy maxReceiveCount=" + count
                        + " differs from configured dlq-max-receive-count=" + consumer.dlqMaxReceiveCount());
            }
        } catch (IllegalStateException failure) {
            throw failure;
        } catch (RuntimeException failure) {
            throw new IllegalStateException("SQS consumer requires a valid RedrivePolicy with maxReceiveCount and a distinct Standard DLQ ARN in the same account and region");
        }
    }
}
