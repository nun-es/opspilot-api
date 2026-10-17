package com.opspilot.messaging.config;

import com.opspilot.messaging.event.TicketCreatedEvent;
import com.opspilot.messaging.event.TicketResolvedEvent;
import com.opspilot.messaging.event.UserInvitationEvent;
import com.opspilot.messaging.consumer.TicketCreatedConsumer;
import com.opspilot.messaging.consumer.TicketResolvedConsumer;
import com.opspilot.messaging.consumer.SlaAlertConsumer;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.support.converter.MessageConverter;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class RabbitConfigTest {

    private final RabbitConfig config = new RabbitConfig();

    @Test
    void shouldDeclareDurableQueueExchangeAndCorrectBinding() {
        Queue queue = config.userInvitationQueue();
        DirectExchange exchange = config.opspilotExchange();
        Binding binding = config.userInvitationBinding(queue, exchange);

        assertEquals(RabbitConfig.USER_INVITATION_QUEUE, queue.getName());
        assertTrue(queue.isDurable());
        assertEquals(RabbitConfig.OPSPILOT_EXCHANGE, exchange.getName());
        assertTrue(exchange.isDurable());
        assertEquals(queue.getName(), binding.getDestination());
        assertEquals(exchange.getName(), binding.getExchange());
        assertEquals(RabbitConfig.USER_INVITED_ROUTING_KEY, binding.getRoutingKey());
    }

    @Test
    void shouldDeclareDurableTicketAnalysisQueueWithCreatedTicketBinding() {
        Queue queue = config.ticketAiAnalysisQueue();
        DirectExchange exchange = config.opspilotExchange();
        Binding binding = config.ticketAiAnalysisBinding(queue, exchange);

        assertEquals(RabbitConfig.TICKET_AI_ANALYSIS_QUEUE, queue.getName());
        assertTrue(queue.isDurable());
        assertEquals(queue.getName(), binding.getDestination());
        assertEquals(exchange.getName(), binding.getExchange());
        assertEquals(RabbitConfig.TICKET_CREATED_ROUTING_KEY, binding.getRoutingKey());
        assertTrue(queue.getArguments().isEmpty());
    }

    @Test
    void shouldBindResolvedEventQueueAndSerializeEvent() {
        Queue queue = config.ticketEmbeddingQueue();
        DirectExchange exchange = config.opspilotExchange();
        Binding binding = config.ticketEmbeddingBinding(queue, exchange);
        assertTrue(queue.isDurable());
        assertTrue(queue.getArguments().isEmpty());
        assertEquals(RabbitConfig.TICKET_EMBEDDING_QUEUE, binding.getDestination());
        assertEquals(RabbitConfig.OPSPILOT_EXCHANGE, binding.getExchange());
        assertEquals(RabbitConfig.TICKET_RESOLVED_ROUTING_KEY, binding.getRoutingKey());
        TicketResolvedEvent event = new TicketResolvedEvent(UUID.randomUUID(), UUID.randomUUID());
        Message message = config.messageConverter().toMessage(event, new MessageProperties());
        assertEquals(event, config.messageConverter().fromMessage(message));
    }

    @Test
    void shouldDeclareDurableEmbeddingDeadLetterTopologyAndIsolateListenerFactory() throws Exception {
        Queue dlq = config.ticketEmbeddingDlq();
        DirectExchange dlx = config.ticketEmbeddingDeadLetterExchange();
        Binding binding = config.ticketEmbeddingDeadLetterBinding(dlq, dlx);

        assertEquals(RabbitConfig.TICKET_EMBEDDING_DLQ, dlq.getName());
        assertTrue(dlq.isDurable());
        assertTrue(dlq.getArguments().isEmpty());
        assertEquals(RabbitConfig.TICKET_EMBEDDING_DLX, dlx.getName());
        assertTrue(dlx.isDurable());
        assertEquals(dlq.getName(), binding.getDestination());
        assertEquals(dlx.getName(), binding.getExchange());
        assertEquals(RabbitConfig.TICKET_EMBEDDING_FAILED_ROUTING_KEY, binding.getRoutingKey());

        RabbitListener resolved = TicketResolvedConsumer.class
                .getMethod("consume", TicketResolvedEvent.class)
                .getAnnotation(RabbitListener.class);
        RabbitListener created = TicketCreatedConsumer.class
                .getMethod("consume", TicketCreatedEvent.class, Message.class)
                .getAnnotation(RabbitListener.class);
        assertEquals("ticketEmbeddingListenerContainerFactory", resolved.containerFactory());
        assertEquals("ticketAiListenerContainerFactory", created.containerFactory());
    }

    @Test
    void shouldDeclareTicketAnalysisDeadLetterTopology() {
        Queue dlq = config.ticketAiAnalysisDlq();
        DirectExchange dlx = config.ticketAiDeadLetterExchange();
        Binding binding = config.ticketAiAnalysisDeadLetterBinding(dlq, dlx);

        assertEquals(RabbitConfig.TICKET_AI_ANALYSIS_DLQ, dlq.getName());
        assertTrue(dlq.isDurable());
        assertEquals(RabbitConfig.TICKET_AI_DEAD_LETTER_EXCHANGE, dlx.getName());
        assertEquals(dlq.getName(), binding.getDestination());
        assertEquals(dlx.getName(), binding.getExchange());
        assertEquals(
                RabbitConfig.TICKET_AI_DEAD_LETTER_ROUTING_KEY,
                binding.getRoutingKey()
        );
    }

    @Test
    void shouldDeclareSlaQueueDlqAndDedicatedRetryFactory() throws Exception {
        Queue queue = config.slaAlertQueue();
        Queue dlq = config.slaAlertDlq();
        DirectExchange dlx = config.slaAlertDeadLetterExchange();
        Binding binding = config.slaAlertDlqBinding(dlq, dlx);

        assertTrue(queue.isDurable());
        assertEquals(RabbitConfig.SLA_ALERT_DLX,
                queue.getArguments().get("x-dead-letter-exchange"));
        assertEquals(RabbitConfig.SLA_ALERT_FAILED_KEY,
                queue.getArguments().get("x-dead-letter-routing-key"));
        assertEquals(RabbitConfig.SLA_ALERT_DLQ, dlq.getName());
        assertEquals(RabbitConfig.SLA_ALERT_FAILED_KEY, binding.getRoutingKey());

        RabbitListener listener = SlaAlertConsumer.class
                .getMethod("consume", com.opspilot.messaging.event.SlaAlertEvent.class)
                .getAnnotation(RabbitListener.class);
        assertEquals("slaAlertListenerContainerFactory", listener.containerFactory());
    }

    @Test
    void shouldSerializeAndDeserializeInvitationEventAsJson() {
        MessageConverter converter = config.messageConverter();
        UserInvitationEvent event = new UserInvitationEvent(
                UUID.randomUUID(), "User", "user@opspilot.com", "token"
        );

        Message message = converter.toMessage(event, new MessageProperties());
        Object decoded = converter.fromMessage(message);

        assertEquals("application/json", message.getMessageProperties().getContentType());
        assertEquals(event, decoded);
    }

    @Test
    void shouldSerializeAndDeserializeCreatedTicketEventAsJson() {
        MessageConverter converter = config.messageConverter();
        TicketCreatedEvent event = new TicketCreatedEvent(
                UUID.randomUUID(), UUID.randomUUID()
        );

        Message message = converter.toMessage(event, new MessageProperties());
        Object decoded = converter.fromMessage(message);

        assertEquals("application/json", message.getMessageProperties().getContentType());
        assertEquals(event, decoded);
    }
}
