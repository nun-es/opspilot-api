package com.opspilot.messaging.sqs.consumer;

import com.opspilot.exception.AiProviderPermanentException;
import com.opspilot.exception.TicketAiAnalysisInProgressException;
import com.opspilot.exception.TicketNotFoundException;
import com.opspilot.messaging.config.SqsConsumerProperties;
import com.opspilot.messaging.config.SqsProperties;
import com.opspilot.messaging.config.SqsTimeouts;
import com.opspilot.service.TicketAiAnalysisPersistenceService;
import com.opspilot.service.TicketAiService;
import lombok.extern.slf4j.Slf4j;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.DeleteMessageRequest;
import software.amazon.awssdk.services.sqs.model.Message;

@Slf4j
public class SqsTicketCreatedMessageHandler {

    private final SqsClient sqsClient;
    private final SqsProperties sqsProperties;
    private final SqsConsumerProperties consumerProperties;
    private final SqsTicketCreatedContract contract;
    private final SqsVisibilityManager visibilityManager;
    private final TicketAiService ticketAiService;
    private final TicketAiAnalysisPersistenceService persistenceService;

    public SqsTicketCreatedMessageHandler(
            SqsClient sqsClient,
            SqsProperties sqsProperties,
            SqsConsumerProperties consumerProperties,
            SqsTicketCreatedContract contract,
            SqsVisibilityManager visibilityManager,
            TicketAiService ticketAiService,
            TicketAiAnalysisPersistenceService persistenceService
    ) {
        this.sqsClient = sqsClient;
        this.sqsProperties = sqsProperties;
        this.consumerProperties = consumerProperties;
        this.contract = contract;
        this.visibilityManager = visibilityManager;
        this.ticketAiService = ticketAiService;
        this.persistenceService = persistenceService;
    }

    public void handle(Message message) {
        SqsTicketCreatedContract.ParsedMessage parsed;
        try {
            parsed = contract.parse(message);
        } catch (SqsMessageContractException failure) {
            log.warn(
                    "Invalid TicketCreated SQS message retained for DLQ. "
                            + "sqsMessageId={}, failure={}",
                    safeMessageId(message.messageId()),
                    failure.getClass().getSimpleName()
            );
            throw failure;
        }

        log.info(
                "Processing TicketCreated from SQS. eventId={}, ticketId={}, receiveCount={}",
                parsed.eventId(),
                parsed.event().ticketId(),
                parsed.receiveCount()
        );

        try (SqsVisibilityManager.VisibilityLease lease =
                     visibilityManager.start(
                             parsed.receiptHandle(),
                             parsed.eventId()
                     )) {
            ticketAiService.analyze(
                    parsed.event().ticketId(),
                    parsed.event().tenantId()
            );
            lease.verifyAcknowledgementAllowed();
            sqsClient.deleteMessage(DeleteMessageRequest.builder()
                    .queueUrl(sqsProperties.queueUrl())
                    .overrideConfiguration(SqsTimeouts.DELETE.override())
                    .receiptHandle(parsed.receiptHandle())
                    .build());
            log.info(
                    "Deleted successfully processed SQS message. eventId={}, ticketId={}",
                    parsed.eventId(),
                    parsed.event().ticketId()
            );
        } catch (RuntimeException failure) {
            markFailedOnFinalDelivery(parsed, failure);
            log.warn(
                    "TicketCreated SQS processing failed; message retained. "
                            + "eventId={}, ticketId={}, receiveCount={}, classification={}, "
                            + "failure={}",
                    parsed.eventId(),
                    parsed.event().ticketId(),
                    parsed.receiveCount(),
                    classification(failure),
                    failure.getClass().getSimpleName()
            );
            throw failure;
        }
    }

    private void markFailedOnFinalDelivery(
            SqsTicketCreatedContract.ParsedMessage parsed,
            RuntimeException failure
    ) {
        if (parsed.receiveCount() < consumerProperties.dlqMaxReceiveCount()
                || failure instanceof TicketAiAnalysisInProgressException) {
            return;
        }
        try {
            persistenceService.markFailed(
                    parsed.event().ticketId(),
                    parsed.event().tenantId()
            );
        } catch (RuntimeException persistenceFailure) {
            failure.addSuppressed(persistenceFailure);
        }
    }

    private String classification(RuntimeException failure) {
        if (failure instanceof SqsMessageContractException
                || failure instanceof TicketNotFoundException
                || failure instanceof AiProviderPermanentException) {
            return "PERMANENT";
        }
        if (failure instanceof TicketAiAnalysisInProgressException) {
            return "CONCURRENT";
        }
        if (failure instanceof SqsVisibilityException) {
            return "VISIBILITY";
        }
        return "TRANSIENT";
    }

    private String safeMessageId(String messageId) {
        if (messageId == null
                || !messageId.matches("[A-Za-z0-9._-]{1,100}")) {
            return "Unknown";
        }
        return messageId;
    }
}
