package com.lottery.infrastructure.persistence;

import com.lottery.domain.activity.ActivityStock.TakeRef;
import com.lottery.domain.activity.StockLedger;
import com.lottery.infrastructure.persistence.mapper.StockLedgerMapper;
import com.lottery.infrastructure.sharding.ShardTransactions;
import java.time.Duration;
import java.util.List;
import org.springframework.stereotype.Repository;

/** Claims in the main database: one row per take, and a claimed count on the activity capped by its stock. */
@Repository
public class MyBatisStockLedger implements StockLedger {

    private final StockLedgerMapper ledger;
    private final ShardTransactions transactions;

    public MyBatisStockLedger(StockLedgerMapper ledger, ShardTransactions transactions) {
        this.ledger = ledger;
        this.transactions = transactions;
    }

    @Override
    public boolean claim(long activityId, TakeRef take) {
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
