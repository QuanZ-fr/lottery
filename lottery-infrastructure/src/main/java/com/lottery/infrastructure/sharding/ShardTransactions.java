package com.lottery.infrastructure.sharding;

import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Runs work in a transaction on one user shard.
 *
 * <p>The route is set before the transaction starts, because the connection is taken when it starts. The
 * transaction is always a new one: a caller may hold a transaction on the main database (the draw reservation
 * lock), and joining it would silently write to the main database. The previous route is restored afterwards.
 */
public final class ShardTransactions {

    private final HashShardRouter router;
    private final TransactionTemplate newTransaction;
    private final TransactionTemplate snapshot;

    public ShardTransactions(HashShardRouter router, PlatformTransactionManager transactionManager) {
        this.router = router;
        this.newTransaction = new TransactionTemplate(transactionManager);
        this.newTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.snapshot = new TransactionTemplate(transactionManager);
        this.snapshot.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.snapshot.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        this.snapshot.setReadOnly(true);
    }

    public <T> T forUser(String userId, TransactionCallback<T> work) {
        return in(router.locate(userId), work);
    }

    public <T> T inMain(TransactionCallback<T> work) {
        return in(null, work);
    }

    public <T> T in(ShardLocation location, TransactionCallback<T> work) {
        return run(location, newTransaction, work);
    }

    /** Read-only, repeatable read: every query of {@code work} sees the same committed state. */
    public <T> T inSnapshot(ShardLocation location, TransactionCallback<T> work) {
        return run(location, snapshot, work);
    }

    private static <T> T run(ShardLocation location, TransactionTemplate transaction, TransactionCallback<T> work) {
        ShardLocation previous = ShardContext.current();
        ShardContext.set(location);
        try {
            return transaction.execute(work);
        } finally {
            ShardContext.set(previous);
        }
    }

    public HashShardRouter router() {
        return router;
    }
}
