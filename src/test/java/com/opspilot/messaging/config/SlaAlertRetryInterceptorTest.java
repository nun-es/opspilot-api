package com.opspilot.messaging.config;

import com.opspilot.messaging.recovery.SlaAlertDeadLetterRecoverer;
import org.aopalliance.intercept.MethodInterceptor;
import org.aopalliance.intercept.MethodInvocation;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.mail.MailAuthenticationException;
import org.springframework.mail.MailSendException;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.*;

class SlaAlertRetryInterceptorTest {

    private final RabbitConfig config = new RabbitConfig();

    @Test
    void retriesTransientSmtpFailureWithConfiguredLimit() throws Throwable {
        SlaAlertDeadLetterRecoverer recoverer = mock(SlaAlertDeadLetterRecoverer.class);
        MethodInvocation invocation = mock(MethodInvocation.class);
        when(invocation.proceed())
                .thenThrow(new MailSendException("smtp down"))
                .thenReturn(null);

        assertNull(interceptor(recoverer, 3).invoke(invocation));

        verify(invocation, times(2)).proceed();
        verifyNoInteractions(recoverer);
    }

    @Test
    void exhaustedTransientFailureGoesToRecoverer() throws Throwable {
        SlaAlertDeadLetterRecoverer recoverer = mock(SlaAlertDeadLetterRecoverer.class);
        MethodInvocation invocation = mock(MethodInvocation.class);
        Message original = new Message("event".getBytes());
        MailSendException failure = new MailSendException("smtp down");
        when(invocation.getArguments()).thenReturn(new Object[]{null, original});
        when(invocation.proceed()).thenThrow(failure);

        assertNull(interceptor(recoverer, 3).invoke(invocation));

        verify(invocation, times(3)).proceed();
        verify(recoverer).recover(original, failure);
    }

    @Test
    void permanentAuthenticationFailureGoesDirectlyToRecoverer() throws Throwable {
        SlaAlertDeadLetterRecoverer recoverer = mock(SlaAlertDeadLetterRecoverer.class);
        MethodInvocation invocation = mock(MethodInvocation.class);
        Message original = new Message("event".getBytes());
        MailAuthenticationException failure =
                new MailAuthenticationException("invalid credentials");
        when(invocation.getArguments()).thenReturn(new Object[]{null, original});
        when(invocation.proceed()).thenThrow(failure);

        assertNull(interceptor(recoverer, 3).invoke(invocation));

        verify(invocation).proceed();
        verify(recoverer).recover(original, failure);
    }

    private MethodInterceptor interceptor(SlaAlertDeadLetterRecoverer recoverer,
                                          int attempts) {
        return config.slaAlertRetryInterceptor(recoverer, attempts,
                Duration.ofMillis(1), 2.0, Duration.ofMillis(2));
    }
}
