package com.opspilot.integration;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationVersion;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

@Testcontainers
class SlaMigrationIntegrationTest {

    @Container
    static PostgreSQLContainer postgres = new PostgreSQLContainer(
            DockerImageName.parse("pgvector/pgvector:pg17")
                    .asCompatibleSubstituteFor("postgres")
    );

    @Test
    void upgradesExistingV25DataAndEnforcesV26FailureIntegrity() {
        Flyway.configure()
                .dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
                .target(MigrationVersion.fromVersion("25"))
                .load()
                .migrate();

        JdbcTemplate jdbc = new JdbcTemplate(new DriverManagerDataSource(
                postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword()));

        UUID tenantId = UUID.randomUUID();
        UUID requesterId = UUID.randomUUID();
        UUID recipientId = UUID.randomUUID();
        UUID serviceId = UUID.randomUUID();
        UUID policyId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        UUID alertId = UUID.randomUUID();
        Instant now = Instant.parse("2026-10-17T15:00:00Z");
        Instant firstDue = now.plus(30, ChronoUnit.MINUTES);
        Instant resolutionDue = now.plus(120, ChronoUnit.MINUTES);

        jdbc.update("INSERT INTO tenants VALUES (?, ?, ?, ?, ?)",
                tenantId, "Migration tenant", "migration-" + tenantId,
                Timestamp.from(now), Timestamp.from(now));
        insertUser(jdbc, requesterId, tenantId, "requester@example.test", now);
        insertUser(jdbc, recipientId, tenantId, "recipient@example.test", now);
        jdbc.update("""
                INSERT INTO services
                    (id, tenant_id, name, status, created_at, updated_at)
                VALUES (?, ?, ?, 'ACTIVE', ?, ?)
                """, serviceId, tenantId, "Payments",
                Timestamp.from(now), Timestamp.from(now));
        jdbc.update("""
                INSERT INTO sla_policies
                    (id, tenant_id, managed_service_id, name, priority,
                     first_response_minutes, resolution_minutes, active,
                     created_at, updated_at)
                VALUES (?, ?, ?, 'High', 'HIGH', 30, 120, TRUE, ?, ?)
                """, policyId, tenantId, serviceId,
                Timestamp.from(now), Timestamp.from(now));
        jdbc.update("""
                INSERT INTO tickets
                    (id, tenant_id, service_id, requester_id, assigned_user_id,
                     sla_policy_id, title, description, type, priority, status,
                     first_response_due_at, resolution_due_at, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, 'Incident', 'Database unavailable',
                        'INCIDENT', 'HIGH', 'IN_PROGRESS', ?, ?, ?, ?)
                """, ticketId, tenantId, serviceId, requesterId, recipientId,
                policyId, Timestamp.from(firstDue), Timestamp.from(resolutionDue),
                Timestamp.from(now), Timestamp.from(now));
        jdbc.update("""
                INSERT INTO ticket_sla_alerts
                    (id, tenant_id, ticket_id, recipient_user_id, kind,
                     due_at, status, created_at)
                VALUES (?, ?, ?, ?, 'RESOLUTION_WARNING', ?, 'PENDING', ?)
                """, alertId, tenantId, ticketId, recipientId,
                Timestamp.from(resolutionDue), Timestamp.from(now));

        Flyway.configure()
                .dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
                .load()
                .migrate();

        assertEquals(firstDue.minus(6, ChronoUnit.MINUTES), timestamp(jdbc,
                "SELECT first_response_warning_at FROM tickets WHERE id = ?", ticketId));
        assertEquals(resolutionDue.minus(24, ChronoUnit.MINUTES), timestamp(jdbc,
                "SELECT resolution_warning_at FROM tickets WHERE id = ?", ticketId));

        jdbc.update("""
                UPDATE ticket_sla_alerts
                SET status = 'FAILED', failed_at = ?, failure_reason = ?
                WHERE id = ?
                """, Timestamp.from(now.plusSeconds(30)), "MailSendException: timeout", alertId);
        assertEquals("FAILED", jdbc.queryForObject(
                "SELECT status FROM ticket_sla_alerts WHERE id = ?", String.class, alertId));
        assertNotNull(timestamp(jdbc,
                "SELECT failed_at FROM ticket_sla_alerts WHERE id = ?", alertId));

        assertThrows(DataIntegrityViolationException.class, () -> jdbc.update("""
                UPDATE ticket_sla_alerts
                SET status = 'PENDING'
                WHERE id = ?
                """, alertId));
    }

    private void insertUser(
            JdbcTemplate jdbc,
            UUID userId,
            UUID tenantId,
            String email,
            Instant now
    ) {
        jdbc.update("""
                INSERT INTO users
                    (id, tenant_id, name, email, password_hash, status,
                     created_at, updated_at)
                VALUES (?, ?, 'User', ?, 'hash', 'ACTIVE', ?, ?)
                """, userId, tenantId, email, Timestamp.from(now), Timestamp.from(now));
    }

    private Instant timestamp(JdbcTemplate jdbc, String sql, UUID id) {
        Timestamp value = jdbc.queryForObject(sql, Timestamp.class, id);
        return value == null ? null : value.toInstant();
    }
}
