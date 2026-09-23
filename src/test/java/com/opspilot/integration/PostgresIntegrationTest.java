package com.opspilot.integration;

import org.springframework.context.annotation.Import;

@Import(PostgresTestConfiguration.class)
public abstract class PostgresIntegrationTest {
}