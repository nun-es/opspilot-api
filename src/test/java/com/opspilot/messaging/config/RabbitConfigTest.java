package com.opspilot.messaging.config;

import com.opspilot.messaging.event.TicketCreatedEvent;
import com.opspilot.messaging.event.UserInvitationEvent;
import org.junit.jupiter.api.Test;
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
