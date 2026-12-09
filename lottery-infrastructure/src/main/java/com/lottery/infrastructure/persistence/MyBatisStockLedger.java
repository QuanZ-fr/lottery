package com.lottery.infrastructure.persistence;

import com.lottery.domain.activity.ActivityStock.TakeRef;
import com.lottery.domain.activity.ParticipationRepository;
import com.lottery.domain.activity.StockLedger;
import com.lottery.infrastructure.persistence.mapper.StockLedgerMapper;
import com.lottery.infrastructure.persistence.row.StockHoldRow;
import com.lottery.infrastructure.sharding.ShardTransactions;
import java.time.Duration;
import java.util.ArrayList;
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
     * release by the stock job cannot also take them off the count.
     */
    private void start(long activityId) {
        List<TakeRef> recordedClaims = new ArrayList<>();
        List<TakeRef> releasedClaims = new ArrayList<>();
        for (StockHoldRow claim : transactions.inMain(status -> ledger.openClaims(activityId))) {
            TakeRef take = new TakeRef(claim.userId(), claim.takeId());
            if (participations.settleExpiredStock(take.userId(), take.takeId())) {
                recordedClaims.add(take);
            } else {
                releasedClaims.add(take);
            }
        }
        long recorded = participations.countTakes(activityId);
        boolean started = transactions.inMain(status -> {
            if (ledger.startLedger(activityId, recorded) == 0) {
                return false;
            }
            recordedClaims.forEach(take -> ledger.confirmClaim(activityId, take.userId(), take.takeId()));
            releasedClaims.forEach(take -> ledger.deleteClaim(activityId, take.userId(), take.takeId()));
            return true;
        });
        if (started) {
            log.info(
                    "Stock ledger of activity {} started at {} recorded participations ({} unconfirmed claims"
                            + " released)",
                    activityId,
                    recorded,
                    releasedClaims.size());
        }
    }

    /** The ledger's state is read in the transaction whose claim failed, under the activity row's lock. */
    private Claim tryClaim(long activityId, TakeRef take) {
        return transactions.inMain(status -> {
            if (ledger.insertClaim(activityId, take.userId(), take.takeId()) == 0) {
                return Claim.CLAIMED;
            }
            if (ledger.countUnit(activityId) == 1) {
                return Claim.CLAIMED;
            }
            status.setRollbackOnly();
            return Boolean.FALSE.equals(ledger.ledgerReady(activityId)) ? Claim.LEDGER_NOT_STARTED : Claim.SOLD_OUT;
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
