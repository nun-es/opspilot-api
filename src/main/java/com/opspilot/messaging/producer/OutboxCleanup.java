package com.opspilot.messaging.producer;

import com.opspilot.repository.OutboxEventRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

/**
 * Deletes outbox events that were published longer than the retention ago.
 * Published rows are kept for a while only to help investigate deliveries;
 * pending events are never deleted.
 */
@Slf4j
@Component
public class OutboxCleanup {

    private final OutboxEventRepository repository;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;
    private final Duration retention;
    private final int batchSize;

    @Autowired
    public OutboxCleanup(
            OutboxEventRepository repository,
            TransactionTemplate transactionTemplate,
            @Value("${app.outbox.cleanup.retention:7d}") Duration retention,
            @Value("${app.outbox.cleanup.batch-size:1000}") int batchSize
    ) {
        this(repository, transactionTemplate, Clock.systemUTC(), retention, batchSize);
    }

    OutboxCleanup(
            OutboxEventRepository repository,
            TransactionTemplate transactionTemplate,
            Clock clock,
            Duration retention,
            int batchSize
    ) {
        if (retention.isNegative() || retention.isZero()) {
            throw new IllegalArgumentException("Outbox cleanup retention must be positive");
        }
        if (batchSize < 1) {
            throw new IllegalArgumentException("Outbox cleanup batch size must be positive");
        }
        this.repository = repository;
        this.transactionTemplate = transactionTemplate;
        this.clock = clock;
        this.retention = retention;
        this.batchSize = batchSize;
    }

    /**
     * Deletes in small transactions, so a large backlog never holds locks or
     * a long transaction. Returns how many events were deleted.
     */
    public int deletePublishedEvents() {
        Instant cutoff = clock.instant().minus(retention);
        int total = 0;
        int deleted;
        do {
            deleted = transactionTemplate.execute(
                    status -> repository.deletePublishedBefore(cutoff, batchSize));
            total += deleted;
        } while (deleted == batchSize);

        if (total > 0) {
            log.info("Deleted published outbox events. count={}, publishedBefore={}", total, cutoff);
        }
        return total;
    }
}
