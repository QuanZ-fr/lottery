package com.lottery.infrastructure.persistence;

import com.lottery.domain.activity.ActivityStock.TakeRef;
import com.lottery.domain.activity.ParticipationRepository;
import com.lottery.domain.activity.StockLedger;
import com.lottery.infrastructure.persistence.mapper.StockLedgerMapper;
import com.lottery.infrastructure.sharding.ShardTransactions;
import java.time.Duration;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Repository;

/** Claims in the main database: one row per take, and a claimed count on the activity capped by its stock. */
@Repository
public class MyBatisStockLedger implements StockLedger {

    private static final Logger log = LoggerFactory.getLogger(MyBatisStockLedger.class);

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
        if (tryClaim(activityId, take)) {
            return true;
        }
        if (Boolean.FALSE.equals(transactions.inMain(status -> ledger.ledgerReady(activityId)))) {
            start(activityId);
            return tryClaim(activityId, take);
        }
        return false;
    }

    /**
     * Starts the ledger of an activity that existed before it, from the user databases. While it is not
     * started no claim commits, so no participation can be recorded meanwhile. Unconfirmed claims are read
     * first: one recorded between the two reads is counted twice, which only makes the activity sell one unit
     * less; one released meanwhile is counted although its release decremented the old value, same effect.
     * Holds are not counted: a take of this version claims its own unit, and those of the stopped version
     * can never be recorded.
     */
    private void start(long activityId) {
        long unconfirmed = transactions.inMain(status -> ledger.countUnconfirmed(activityId));
        long recorded = participations.countTakes(activityId);
        if (transactions.inMain(status -> ledger.startLedger(activityId, recorded + unconfirmed)) == 1) {
            log.info(
                    "Stock ledger of activity {} started at {} claimed units ({} recorded participations)",
                    activityId,
                    recorded + unconfirmed,
                    recorded);
        }
    }

    private boolean tryClaim(long activityId, TakeRef take) {
        return transactions.inMain(status -> {
            if (ledger.insertClaim(activityId, take.userId(), take.takeId()) == 0) {
                return true;
            }
            if (ledger.countUnit(activityId) == 1) {
                return true;
            }
            status.setRollbackOnly();
            return false;
        });
    }

    @Override
    public void confirm(long activityId, TakeRef take) {
        transactions.inMain(status -> ledger.confirmClaim(activityId, take.userId(), take.takeId()));
    }

    @Override
    public void release(long activityId, TakeRef take) {
        transactions.inMain(status -> {
            if (ledger.deleteClaim(activityId, take.userId(), take.takeId()) == 1) {
                ledger.uncountUnit(activityId);
            }
            return null;
        });
    }

    @Override
    public List<TakeRef> unconfirmed(long activityId, Duration olderThan) {
        return transactions.inMain(status -> ledger.unconfirmedClaims(activityId, olderThan.toSeconds())).stream()
                .map(claim -> new TakeRef(claim.userId(), claim.takeId()))
                .toList();
    }
}
