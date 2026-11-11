package com.opspilot.integration;

import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.containers.wait.strategy.WaitAllStrategy;

import java.time.Duration;

/** Per-class broker: wait for completed boot and AMQP connectivity, including on cold Docker starts. */
public final class RabbitTestContainer {
    private RabbitTestContainer() {
    }

    public static GenericContainer<?> create() {
        return new GenericContainer<>("rabbitmq:4-management")
                .withExposedPorts(5672)
                .waitingFor(new WaitAllStrategy()
                        .withStrategy(Wait.forLogMessage(".*Server startup complete;.*", 1))
                        .withStrategy(Wait.forListeningPort()))
                .withStartupTimeout(Duration.ofMinutes(2));
    }
}
