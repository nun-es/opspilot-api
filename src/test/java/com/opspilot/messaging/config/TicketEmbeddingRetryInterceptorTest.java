package com.opspilot.messaging.config;

import com.opspilot.exception.AiProviderPermanentException;
import com.opspilot.exception.AiProviderTransientException;
import org.aopalliance.intercept.MethodInterceptor;
import org.aopalliance.intercept.MethodInvocation;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.retry.MessageRecoverer;
import org.springframework.dao.DataAccessResourceFailureException;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class TicketEmbeddingRetryInterceptorTest {

    private final RabbitConfig config = new RabbitConfig();

    private MethodInterceptor interceptor(MessageRecoverer recoverer, int attempts) {
        return config.ticketEmbeddingRetryInterceptor(recoverer, attempts,
                Duration.ofMillis(1), 2.0, Duration.ofMillis(2));
    }

    @Test
    void recoversAfterTransientOllamaFailure() throws Throwable {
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
        AiProviderTransientException failure = new AiProviderTransientException(
                "connection refused", new RuntimeException());
        when(invocation.getArguments()).thenReturn(new Object[]{null, original});
        when(invocation.proceed()).thenThrow(failure);

        assertNull(interceptor(recoverer, 3).invoke(invocation));

        verify(invocation, times(3)).proceed();
        verify(recoverer).recover(original, failure);
    }

    @Test
    void retriesTransientDatabaseFailure() throws Throwable {
        MessageRecoverer recoverer = mock(MessageRecoverer.class);
        MethodInvocation invocation = mock(MethodInvocation.class);
        when(invocation.proceed())
                .thenThrow(new DataAccessResourceFailureException("database down"))
                .thenReturn(null);

        assertNull(interceptor(recoverer, 2).invoke(invocation));

        verify(invocation, times(2)).proceed();
        verifyNoInteractions(recoverer);
    }

    @Test
    void sendsPermanentFailureDirectlyToDlq() throws Throwable {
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
    void doesNotRetryUnexpectedPermanentValidationFailure() throws Throwable {
        MessageRecoverer recoverer = mock(MessageRecoverer.class);
        MethodInvocation invocation = mock(MethodInvocation.class);
        Message original = new Message("original-event".getBytes());
        IllegalStateException failure = new IllegalStateException("invalid vector");
        when(invocation.getArguments()).thenReturn(new Object[]{null, original});
        when(invocation.proceed()).thenThrow(failure);

        assertNull(interceptor(recoverer, 3).invoke(invocation));

        verify(invocation).proceed();
        verify(recoverer).recover(original, failure);
    }
}
