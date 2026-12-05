package com.opspilot.messaging.config;

import com.opspilot.exception.AiProviderPermanentException;
import com.opspilot.exception.AiProviderTransientException;
import org.aopalliance.intercept.MethodInterceptor;
import org.aopalliance.intercept.MethodInvocation;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.rabbit.retry.MessageRecoverer;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TicketCorrelationRabbitConfigTest {

    private final RabbitConfig config = new RabbitConfig();

    @Test
    void bindsCorrelationQueueToTheEventsExchange() {
        Queue queue = config.ticketCorrelationQueue();
        DirectExchange exchange = config.opspilotExchange();

        Binding binding = config.ticketCorrelationBinding(queue, exchange);

        assertEquals(RabbitConfig.TICKET_CORRELATION_QUEUE, queue.getName());
        assertTrue(queue.isDurable());
        assertEquals(RabbitConfig.TICKET_CORRELATION_QUEUE, binding.getDestination());
        assertEquals(RabbitConfig.OPSPILOT_EXCHANGE, binding.getExchange());
        assertEquals(RabbitConfig.TICKET_CORRELATION_ROUTING_KEY, binding.getRoutingKey());
    }

    @Test
    void declaresDurableDeadLetterTopology() {
        Queue dlq = config.ticketCorrelationDlq();
        DirectExchange dlx = config.ticketCorrelationDeadLetterExchange();

        Binding binding = config.ticketCorrelationDeadLetterBinding(dlq, dlx);

        assertEquals(RabbitConfig.TICKET_CORRELATION_DLQ, dlq.getName());
        assertTrue(dlq.isDurable());
        assertEquals(RabbitConfig.TICKET_CORRELATION_DLX, dlx.getName());
        assertTrue(dlx.isDurable());
        assertEquals(RabbitConfig.TICKET_CORRELATION_DLQ, binding.getDestination());
        assertEquals(RabbitConfig.TICKET_CORRELATION_DLX, binding.getExchange());
        assertEquals(
                RabbitConfig.TICKET_CORRELATION_FAILED_ROUTING_KEY,
                binding.getRoutingKey()
        );
    }

    @Test
    void retriesTransientFailureAndThenRecovers() throws Throwable {
        MessageRecoverer recoverer = mock(MessageRecoverer.class);
        MethodInvocation invocation = mock(MethodInvocation.class);
        when(invocation.proceed())
                .thenThrow(new AiProviderTransientException("timeout", new RuntimeException()))
                .thenReturn(null);

        assertNull(interceptor(recoverer, 3).invoke(invocation));

        verify(invocation, times(2)).proceed();
        verify(recoverer, never()).recover(any(), any());
    }

    @Test
    void sendsOriginalMessageToDlqAfterConfiguredAttempts() throws Throwable {
        MessageRecoverer recoverer = mock(MessageRecoverer.class);
        MethodInvocation invocation = mock(MethodInvocation.class);
        Message original = new Message("original-event".getBytes());
        AiProviderTransientException failure =
                new AiProviderTransientException("offline", new RuntimeException());
        when(invocation.getArguments()).thenReturn(new Object[]{null, original});
        when(invocation.proceed()).thenThrow(failure);

        assertNull(interceptor(recoverer, 3).invoke(invocation));

        verify(invocation, times(3)).proceed();
        verify(recoverer).recover(original, failure);
    }

    @Test
    void doesNotRetryPermanentFailure() throws Throwable {
        MessageRecoverer recoverer = mock(MessageRecoverer.class);
        MethodInvocation invocation = mock(MethodInvocation.class);
        Message original = new Message("original-event".getBytes());
        AiProviderPermanentException failure = new AiProviderPermanentException("invalid model");
        when(invocation.getArguments()).thenReturn(new Object[]{null, original});
        when(invocation.proceed()).thenThrow(failure);

        assertNull(interceptor(recoverer, 3).invoke(invocation));

        verify(invocation).proceed();
        verify(recoverer).recover(original, failure);
    }

    @Test
    void rejectsNonPositiveAttemptLimits() {
        MessageRecoverer recoverer = mock(MessageRecoverer.class);

        IllegalArgumentException correlation = assertThrows(
                IllegalArgumentException.class,
                () -> interceptor(recoverer, 0)
        );
        IllegalArgumentException embedding = assertThrows(
                IllegalArgumentException.class,
                () -> config.ticketEmbeddingRetryInterceptor(
                        recoverer, 0, Duration.ofMillis(1), 2.0, Duration.ofMillis(2))
        );

        assertEquals("Incident correlation max attempts must be positive", correlation.getMessage());
        assertEquals("Embedding max attempts must be positive", embedding.getMessage());
    }

    private MethodInterceptor interceptor(MessageRecoverer recoverer, int attempts) {
        return config.ticketCorrelationRetryInterceptor(
                recoverer, attempts, Duration.ofMillis(1), 2.0, Duration.ofMillis(2));
    }
}
