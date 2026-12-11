package com.opspilot.messaging.config;

import org.aopalliance.intercept.MethodInterceptor;
import org.aopalliance.intercept.MethodInvocation;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.rabbit.retry.MessageRecoverer;
import org.springframework.mail.MailAuthenticationException;
import org.springframework.mail.MailSendException;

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

class UserInvitationRabbitConfigTest {

    private final RabbitConfig config = new RabbitConfig();

    @Test
    void keepsInvitationQueueWithoutNewArguments() {
        Queue queue = config.userInvitationQueue();

        assertEquals(RabbitConfig.USER_INVITATION_QUEUE, queue.getName());
        assertTrue(queue.isDurable());
        assertTrue(queue.getArguments().isEmpty(),
                "brokers may already have this queue; new arguments would fail its declaration");
    }

    @Test
    void declaresDurableDeadLetterTopology() {
        Queue dlq = config.userInvitationDlq();
        DirectExchange dlx = config.userInvitationDeadLetterExchange();

        Binding binding = config.userInvitationDeadLetterBinding(dlq, dlx);

        assertEquals(RabbitConfig.USER_INVITATION_DLQ, dlq.getName());
        assertTrue(dlq.isDurable());
        assertEquals(RabbitConfig.USER_INVITATION_DLX, dlx.getName());
        assertTrue(dlx.isDurable());
        assertEquals(RabbitConfig.USER_INVITATION_DLQ, binding.getDestination());
        assertEquals(RabbitConfig.USER_INVITATION_DLX, binding.getExchange());
        assertEquals(RabbitConfig.USER_INVITATION_FAILED_ROUTING_KEY, binding.getRoutingKey());
    }

    @Test
    void retriesTransientSmtpFailureAndThenSucceeds() throws Throwable {
        MessageRecoverer recoverer = mock(MessageRecoverer.class);
        MethodInvocation invocation = mock(MethodInvocation.class);
        when(invocation.proceed())
                .thenThrow(new MailSendException("smtp down"))
                .thenReturn(null);

        assertNull(interceptor(recoverer, 3).invoke(invocation));

        verify(invocation, times(2)).proceed();
        verify(recoverer, never()).recover(any(), any());
    }

    @Test
    void sendsOriginalMessageToDlqAfterConfiguredAttempts() throws Throwable {
        MessageRecoverer recoverer = mock(MessageRecoverer.class);
        MethodInvocation invocation = mock(MethodInvocation.class);
        Message original = new Message("invitation".getBytes());
        MailSendException failure = new MailSendException("smtp down");
        when(invocation.getArguments()).thenReturn(new Object[]{null, original});
        when(invocation.proceed()).thenThrow(failure);

        assertNull(interceptor(recoverer, 3).invoke(invocation));

        verify(invocation, times(3)).proceed();
        verify(recoverer).recover(original, failure);
    }

    @Test
    void sendsPermanentFailureToDlqWithoutRetrying() throws Throwable {
        MessageRecoverer recoverer = mock(MessageRecoverer.class);
        MethodInvocation invocation = mock(MethodInvocation.class);
        Message original = new Message("invitation".getBytes());
        MailAuthenticationException failure =
                new MailAuthenticationException("invalid credentials");
        when(invocation.getArguments()).thenReturn(new Object[]{null, original});
        when(invocation.proceed()).thenThrow(failure);

        assertNull(interceptor(recoverer, 3).invoke(invocation));

        verify(invocation).proceed();
        verify(recoverer).recover(original, failure);
    }

    @Test
    void rejectsNonPositiveAttemptLimit() {
        MessageRecoverer recoverer = mock(MessageRecoverer.class);

        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> interceptor(recoverer, 0)
        );

        assertEquals("User invitation max attempts must be positive", exception.getMessage());
    }

    private MethodInterceptor interceptor(MessageRecoverer recoverer, int attempts) {
        return config.userInvitationRetryInterceptor(
                recoverer, attempts, Duration.ofMillis(1), 2.0, Duration.ofMillis(2));
    }
}
