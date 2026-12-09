package com.lottery.domain.activity;

import com.lottery.domain.activity.ActivityStock.TakeRef;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.OptionalLong;

/**
 * Repairs what the live stock counter cannot repair itself:
 *
 * <ul>
 *   <li>units left in flight by a process that stopped between taking the unit and recording the participation:
 *       confirmed if the participation exists, given back otherwise;
 *   <li>holds left by a process that stopped before Redis counted the unit, which a counter rebuild would
 *       otherwise count as used: released;
 *   <li>a stale counter, for example after a Redis failover to a replica that missed the latest takes: it can
 *       never count fewer units than the participations recorded, so if it does it is dropped and rebuilt;
 *   <li>claims in the stock ledger of takes that were never recorded, left by a request that stopped: released;
 *   <li>the remaining stock shown in the database, recomputed from the participations actually recorded.
 * </ul>
 *
 * <p>The recorded participations are the source of truth: the counter itself is rebuilt from them when Redis
 * loses it.
 */
public final class ActivityStockReconciliation {

    private final ActivityRepository activities;
    private final ParticipationRepository participations;
    private final ActivityStock stock;
    private final StockLedger ledger;
    private final Clock clock;
    private final Duration staleAfter;

    /** @param staleAfter how long a unit may stay in flight: well above the slowest draw request */
    public ActivityStockReconciliation(
            ActivityRepository activities,
            ParticipationRepository participations,
            ActivityStock stock,
            StockLedger ledger,
            Clock clock,
            Duration staleAfter) {
        this.activities = activities;
        this.participations = participations;
        this.stock = stock;
        this.ledger = ledger;
        this.clock = clock;
        this.staleAfter = staleAfter;
    }

    /** What one reconciliation did. */
    public record Result(
            int confirmed,
            int givenBack,
            int holdsReleased,
            int claimsReleased,
            boolean counterDiscarded,
            int remainingStock) {}

    public Result reconcile(Activity activity) {
        long activityId = activity.activityId();
        int confirmed = 0;
        int givenBack = 0;
        Instant staleBefore = clock.instant().minus(staleAfter);
        for (TakeRef take : stock.inFlightSince(activityId, staleBefore)) {
            if (settle(activityId, take)) {
                confirmed++;
            } else {
                givenBack++;
            }
        }
        int holdsReleased = 0;
        for (TakeRef hold : participations.staleHolds(activityId, staleAfter)) {
            if (!settle(activityId, hold)) {
                holdsReleased++;
            }
        }
        int claimsReleased = 0;
        for (TakeRef claim : ledger.unconfirmed(activityId, staleAfter)) {
            if (!settle(activityId, claim)) {
                claimsReleased++;
            }
        }
        // Read the records first: a healthy counter counts at least every take recorded before it is read.
        long used = participations.countTakes(activityId);
        OptionalLong counted = stock.counted(activityId);
        boolean counterDiscarded = counted.isPresent() && counted.getAsLong() < used;
        if (counterDiscarded) {
            stock.discardCounter(activityId);
        }
        int remaining = (int) Math.max(0, activity.stockCount() - used);
        activities.storeStockSurplus(activityId, remaining);
        return new Result(confirmed, givenBack, holdsReleased, claimsReleased, counterDiscarded, remaining);
    }

    /**
     * Closes a stale take under the user's database lock: a recorded take keeps its unit and its claim; any
     * other is marked released, so that it can never be recorded, and then gives both back. Giving back what the
     * take does not hold does nothing.
     *
     * @return whether the take was recorded
     */
    private boolean settle(long activityId, TakeRef take) {
        if (participations.settleExpiredStock(take.userId(), take.takeId())) {
            stock.confirm(activityId, take);
            ledger.confirm(activityId, take);
            return true;
        }
        stock.giveBack(activityId, take);
        ledger.release(activityId, take);
        return false;
    }
}
