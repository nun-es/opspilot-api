package com.opspilot.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.boot.mail.autoconfigure.MailSenderAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.env.PropertySource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mail.javamail.JavaMailSenderImpl;

import java.io.IOException;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Binds the real {@code application.yaml}: the SMTP server comes from
 * {@code MAIL_HOST} and {@code MAIL_PORT}, keeping the previous values as defaults.
 */
class MailConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(MailSenderAutoConfiguration.class))
            .withInitializer(context -> {
                for (PropertySource<?> source : applicationYaml()) {
                    context.getEnvironment().getPropertySources().addLast(source);
                }
            })
            .withPropertyValues("MAIL_USERNAME=dev@example.com", "MAIL_PASSWORD=secret");

    @Test
    void keepsGmailAsTheDefaultSmtpServer() {
        runner.run(context -> {
            JavaMailSenderImpl sender = context.getBean(JavaMailSenderImpl.class);
            assertThat(sender.getHost()).isEqualTo("smtp.gmail.com");
            assertThat(sender.getPort()).isEqualTo(587);
        });
    }

    @Test
    void readsSmtpServerFromEnvironment() {
        runner.withPropertyValues("MAIL_HOST=mail.internal.test", "MAIL_PORT=2525")
                .run(context -> {
                    JavaMailSenderImpl sender = context.getBean(JavaMailSenderImpl.class);
                    assertThat(sender.getHost()).isEqualTo("mail.internal.test");
                    assertThat(sender.getPort()).isEqualTo(2525);
                    assertThat(sender.getUsername()).isEqualTo("dev@example.com");
                });
    }

    private static List<PropertySource<?>> applicationYaml() {
        try {
            return new YamlPropertySourceLoader()
                    .load("application.yaml", new ClassPathResource("application.yaml"));
        } catch (IOException exception) {
            throw new IllegalStateException(exception);
        }
    }
}
