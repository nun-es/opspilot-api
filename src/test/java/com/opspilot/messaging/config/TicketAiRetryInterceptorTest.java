package com.opspilot.messaging.config;

import com.opspilot.exception.AiProviderPermanentException;
import com.opspilot.messaging.recovery.TicketAiDeadLetterRecoverer;
import org.aopalliance.intercept.MethodInterceptor;
import org.aopalliance.intercept.MethodInvocation;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TicketAiRetryInterceptorTest {

    private final RabbitConfig config = new RabbitConfig();

    @Test
    void shouldRetryTemporaryFailureAndThenSucceed() throws Throwable {
        TicketAiDeadLetterRecoverer recoverer = mock(
                TicketAiDeadLetterRecoverer.class
        );
        MethodInvocation invocation = mock(MethodInvocation.class);
        when(invocation.proceed())
                .thenThrow(new IllegalStateException("temporary"))
                .thenReturn(null);
        MethodInterceptor interceptor = config.ticketAiRetryInterceptor(recoverer);

        assertNull(interceptor.invoke(invocation));

        verify(invocation, org.mockito.Mockito.times(2)).proceed();
        verify(recoverer, never()).recover(
                org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any()
        );
    }

    @Test
    void shouldRecoverAfterThreeTotalAttempts() throws Throwable {
        TicketAiDeadLetterRecoverer recoverer = mock(
                TicketAiDeadLetterRecoverer.class
        );
        MethodInvocation invocation = mock(MethodInvocation.class);
        Message message = new Message("original".getBytes());
        IllegalStateException failure = new IllegalStateException("unavailable");
        when(invocation.getArguments()).thenReturn(new Object[]{null, message});
        when(invocation.proceed()).thenThrow(failure);
        MethodInterceptor interceptor = config.ticketAiRetryInterceptor(recoverer);

        assertNull(interceptor.invoke(invocation));

        verify(invocation, org.mockito.Mockito.times(3)).proceed();
        verify(recoverer).recover(message, failure);
    }

    @Test
    void shouldNotRetryPermanentFailure() throws Throwable {
        TicketAiDeadLetterRecoverer recoverer = mock(
                TicketAiDeadLetterRecoverer.class
        );
        MethodInvocation invocation = mock(MethodInvocation.class);
        Message message = new Message("original".getBytes());
        AiProviderPermanentException failure = new AiProviderPermanentException(
                "invalid response"
        );
        when(invocation.getArguments()).thenReturn(new Object[]{null, message});
        when(invocation.proceed()).thenThrow(failure);
        MethodInterceptor interceptor = config.ticketAiRetryInterceptor(recoverer);

        assertNull(interceptor.invoke(invocation));

        verify(invocation).proceed();
        verify(recoverer).recover(message, failure);
    }
}
