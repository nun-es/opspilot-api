package com.opspilot.messaging.producer;

import com.opspilot.repository.OutboxEventRepository;
import com.opspilot.support.RecordingTransactionManager;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class OutboxCleanupTest {

    private static final Instant NOW = Instant.parse("2026-12-09T12:00:00Z");
    private static final Instant CUTOFF = NOW.minus(Duration.ofDays(7));

    private final OutboxEventRepository repository = mock(OutboxEventRepository.class);
    private final OutboxCleanup cleanup = new OutboxCleanup(
            repository,
            new RecordingTransactionManager().template(),
            Clock.fixed(NOW, ZoneOffset.UTC),
            Duration.ofDays(7),
            100
    );

    @Test
    void deletesInBatchesUntilBacklogIsGone() {
        when(repository.deletePublishedBefore(CUTOFF, 100)).thenReturn(100, 100, 37);

        assertEquals(237, cleanup.deletePublishedEvents());

        verify(repository, times(3)).deletePublishedBefore(CUTOFF, 100);
    }

    @Test
    void stopsAfterOneQueryWhenNothingIsOldEnough() {
        when(repository.deletePublishedBefore(CUTOFF, 100)).thenReturn(0);

        assertEquals(0, cleanup.deletePublishedEvents());

        verify(repository, times(1)).deletePublishedBefore(CUTOFF, 100);
    }

    @Test
    void rejectsInvalidConfiguration() {
        var transactions = new RecordingTransactionManager().template();
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);

        assertThrows(IllegalArgumentException.class,
                () -> new OutboxCleanup(repository, transactions, clock, Duration.ZERO, 100));
        assertThrows(IllegalArgumentException.class,
                () -> new OutboxCleanup(repository, transactions, clock, Duration.ofDays(7), 0));
    }
}
