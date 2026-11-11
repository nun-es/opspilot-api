package com.opspilot.messaging.config;

import com.opspilot.messaging.sqs.consumer.SqsTicketCreatedConsumer;
import com.opspilot.service.TicketAiAnalysisPersistenceService;
import com.opspilot.service.TicketAiService;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.GetQueueAttributesRequest;
import software.amazon.awssdk.services.sqs.model.GetQueueAttributesResponse;
import software.amazon.awssdk.services.sqs.model.QueueAttributeName;
import software.amazon.awssdk.services.sqs.model.ReceiveMessageRequest;
import software.amazon.awssdk.services.sqs.model.ReceiveMessageResponse;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class SqsConsumerConfigTest {

    private final ApplicationContextRunner contextRunner =
            new ApplicationContextRunner()
                    .withUserConfiguration(SqsConfig.class, SqsConsumerConfig.class);

    @Test
    void shouldKeepConsumerAndAwsClientDisabledByDefault() {
        contextRunner.run(context -> {
            assertThat(context).doesNotHaveBean(SqsTicketCreatedConsumer.class);
            assertThat(context).hasSingleBean(SqsConsumerProperties.class);
            assertThat(context.getBean(SqsConsumerProperties.class).enabled())
                    .isFalse();
        });
    }
    private ApplicationContextRunner enabledConsumer(SqsClient client) {
        return new ApplicationContextRunner()
                .withInitializer(context -> context.getBeanFactory().setConversionService(
                        org.springframework.boot.convert.ApplicationConversionService.getSharedInstance()))
                .withUserConfiguration(SqsConsumerConfig.class)
                .withPropertyValues("opspilot.aws.sqs.consumer.enabled=true")
                .withBean(SqsProperties.class, () -> new SqsProperties(true, "us-east-1",
                        "https://sqs.us-east-1.amazonaws.com/123456789012/test", false))
                .withBean(SqsClient.class, () -> client)
                .withBean(ObjectMapper.class, ObjectMapper::new)
                .withBean(TicketAiService.class,
                        () -> mock(TicketAiService.class))
                .withBean(TicketAiAnalysisPersistenceService.class,
                        () -> mock(TicketAiAnalysisPersistenceService.class));
    }

    @Test
    void shouldRefuseToStartPollingWithoutDlqEvenWhenOptionalVerificationIsOff() {
        var client = mock(SqsClient.class);
        when(client.getQueueAttributes(any(
                GetQueueAttributesRequest.class)))
                .thenReturn(GetQueueAttributesResponse.builder().build());
        enabledConsumer(client).run(context -> {
            assertThat(context).hasFailed();
            assertThat(context.getStartupFailure()).hasRootCauseMessage(
                    "SQS consumer requires a valid RedrivePolicy with maxReceiveCount and a distinct Standard DLQ ARN in the same account and region");
            verify(client, never()).receiveMessage(
                    any(ReceiveMessageRequest.class));
        });
    }

    @Test
    void shouldConsumeOldMessagesIndependentlyOfProducerSelection() {
        var client = mock(SqsClient.class);
        when(client.getQueueAttributes(any(
                GetQueueAttributesRequest.class)))
                .thenReturn(GetQueueAttributesResponse.builder()
                        .attributes(java.util.Map.of(QueueAttributeName.REDRIVE_POLICY,
                                "{\"maxReceiveCount\":5,\"deadLetterTargetArn\":\"arn:aws:sqs:us-east-1:123456789012:dlq\"}"))
                        .build());
        when(client.receiveMessage(any(
                ReceiveMessageRequest.class)))
                .thenAnswer(invocation -> {
                    Thread.sleep(10);
                    return ReceiveMessageResponse.builder().build();
                });
        enabledConsumer(client).withPropertyValues("opspilot.messaging.ticket-created.provider=rabbitmq")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context.getBean(SqsTicketCreatedConsumer.class).isRunning()).isTrue();
                });
    }

}
