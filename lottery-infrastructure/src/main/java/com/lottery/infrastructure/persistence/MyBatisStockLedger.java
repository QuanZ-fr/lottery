package com.lottery.infrastructure.persistence;

import com.lottery.domain.activity.ActivityStock.TakeRef;
import com.lottery.domain.activity.ParticipationRepository;
import com.lottery.domain.activity.StockLedger;
import com.lottery.infrastructure.persistence.mapper.StockLedgerMapper;
import com.lottery.infrastructure.persistence.row.StockHoldRow;
import com.lottery.infrastructure.sharding.ShardTransactions;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.stereotype.Repository;

/** Claims in the main database: one row per take, and a claimed count on the activity capped by its stock. */
@Repository
public class MyBatisStockLedger implements StockLedger {

    private static final Logger log = LoggerFactory.getLogger(MyBatisStockLedger.class);
    private static final int MAX_LOCK_ATTEMPTS = 3;

    private final StockLedgerMapper ledger;
    private final ShardTransactions transactions;
    private final ParticipationRepository participations;

    public MyBatisStockLedger(
            StockLedgerMapper ledger, ShardTransactions transactions, ParticipationRepository participations) {
        this.ledger = ledger;
        this.transactions = transactions;
        this.participations = participations;
    }

    @Override
    public boolean claim(long activityId, TakeRef take) {
        Claim claim = tryClaim(activityId, take);
        if (claim == Claim.LEDGER_NOT_STARTED) {
            // Another request may be starting it too: starting is a no-op once one has, and the claim is then
            // tried again either way.
            start(activityId);
            claim = tryClaim(activityId, take);
        }
        return claim == Claim.CLAIMED;
    }

    private enum Claim {
        CLAIMED,
        SOLD_OUT,
        LEDGER_NOT_STARTED
    }

    /**
     * Starts the ledger of an activity that existed before it, from the user databases. Until it is started no
     * claim commits, and the processes of the earlier version are stopped, so no participation can be recorded
     * meanwhile.
     *
     * <p>Claims left unconfirmed (a process that stopped between recording and confirming, or between claiming
     * and recording) are settled first under the user database's lock: a recorded take keeps its claim, which
     * is confirmed, and is counted with the recorded participations; any other take is marked released, so
     * that it can never be recorded, and its claim is dropped. The claimed count is then exactly the recorded
     * participations. Those claims are confirmed and dropped in the transaction that starts the ledger, so a
     * release by the stock job cannot also take them off the count; if another request started the ledger
     * first, that transaction is rolled back.
     */
    private void start(long activityId) {
        Map<TakeRef, Boolean> settled = new LinkedHashMap<>();
        for (StockHoldRow claim : transactions.inMain(status -> ledger.openClaims(activityId))) {
            settled.put(
                    new TakeRef(claim.userId(), claim.takeId()),
                    participations.settleExpiredStock(claim.userId(), claim.takeId()));
        }
        long recorded = participations.countTakes(activityId);
        boolean started = onLockConflictRetry(() -> transactions.inMain(status -> {
            // Claim rows first, in key order, then the activity row: the order of every claim and release.
            settled.forEach((take, wasRecorded) -> {
                if (wasRecorded) {
                    ledger.confirmClaim(activityId, take.userId(), take.takeId());
                } else {
                    ledger.deleteClaim(activityId, take.userId(), take.takeId());
                }
            });
            if (ledger.startLedger(activityId, recorded) == 0) {
                status.setRollbackOnly();
                return false;
            }
            return true;
        }));
        if (started) {
            log.info(
                    "Stock ledger of activity {} started at {} recorded participations ({} unconfirmed claims"
                            + " released)",
                    activityId,
                    recorded,
                    settled.values().stream()
                            .filter(wasRecorded -> !wasRecorded)
                            .count());
        }
    }

    /** The ledger's state is read in the transaction whose claim failed, under the activity row's lock. */
    private Claim tryClaim(long activityId, TakeRef take) {
        return onLockConflictRetry(() -> transactions.inMain(status -> {
            if (ledger.insertClaim(activityId, take.userId(), take.takeId()) == 0) {
                return Claim.CLAIMED;
            }
            if (ledger.countUnit(activityId) == 1) {
                return Claim.CLAIMED;
            }
            status.setRollbackOnly();
            return Boolean.FALSE.equals(ledger.ledgerReady(activityId)) ? Claim.LEDGER_NOT_STARTED : Claim.SOLD_OUT;
        }));
    }

    @Override
    public void confirm(long activityId, TakeRef take) {
        onLockConflictRetry(
                () -> transactions.inMain(status -> ledger.confirmClaim(activityId, take.userId(), take.takeId())));
    }

    @Override
    public void release(long activityId, TakeRef take) {
        onLockConflictRetry(() -> transactions.inMain(status -> {
            if (ledger.deleteClaim(activityId, take.userId(), take.takeId()) == 1) {
                ledger.uncountUnit(activityId);
            }
            return null;
        }));
    }

    /**
     * Every transaction here locks claim rows before the activity row, but InnoDB can still pick one as a
     * deadlock victim (gap locks, lock waits on the hot activity row). Each runs in its own transaction, rolled
     * back whole, and a claim of the same take is idempotent, so it is run again rather than failing the draw.
     */
    private static <T> T onLockConflictRetry(Supplier<T> transaction) {
        for (int attempt = 1; ; attempt++) {
            try {
                return transaction.get();
            } catch (PessimisticLockingFailureException conflict) {
                if (attempt == MAX_LOCK_ATTEMPTS) {
                    throw conflict;
                }
                log.warn("Stock ledger transaction lost a lock conflict, attempt {} of {}", attempt, MAX_LOCK_ATTEMPTS);
            }
        }
    }

    @Override
    public List<TakeRef> unconfirmed(long activityId, Duration olderThan) {
        return transactions.inMain(status -> ledger.unconfirmedClaims(activityId, olderThan.toSeconds())).stream()
                .map(claim -> new TakeRef(claim.userId(), claim.takeId()))
                .toList();
    }
}
