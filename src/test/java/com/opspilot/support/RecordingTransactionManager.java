package com.opspilot.support;

import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.concurrent.atomic.AtomicInteger;

/** Transaction manager for unit tests that only tracks whether a transaction is open. */
public class RecordingTransactionManager implements PlatformTransactionManager {

    private final AtomicInteger openTransactions = new AtomicInteger();

    public TransactionTemplate template() {
        return new TransactionTemplate(this);
    }

    public boolean inTransaction() {
        return openTransactions.get() > 0;
    }

    @Override
    public TransactionStatus getTransaction(TransactionDefinition definition) {
        openTransactions.incrementAndGet();
        return new SimpleTransactionStatus();
    }

    @Override
    public void commit(TransactionStatus status) {
        openTransactions.decrementAndGet();
    }

    @Override
    public void rollback(TransactionStatus status) {
        openTransactions.decrementAndGet();
    }
}
