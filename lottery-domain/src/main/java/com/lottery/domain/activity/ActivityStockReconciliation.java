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
    private final Clock clock;
    private final Duration staleAfter;

    /** @param staleAfter how long a unit may stay in flight: well above the slowest draw request */
    public ActivityStockReconciliation(
            ActivityRepository activities,
            ParticipationRepository participations,
            ActivityStock stock,
            Clock clock,
            Duration staleAfter) {
        this.activities = activities;
        this.participations = participations;
        this.stock = stock;
        this.clock = clock;
        this.staleAfter = staleAfter;
    }

    /** What one reconciliation did. */
    public record Result(
            int confirmed, int givenBack, int holdsReleased, boolean counterDiscarded, int remainingStock) {}

    public Result reconcile(Activity activity) {
        long activityId = activity.activityId();
        int confirmed = 0;
        int givenBack = 0;
        Instant staleBefore = clock.instant().minus(staleAfter);
        for (TakeRef take : stock.inFlightSince(activityId, staleBefore)) {
            if (participations.settleExpiredStock(take.userId(), take.takeId())) {
                stock.confirm(activityId, take);
                confirmed++;
            } else {
                stock.giveBack(activityId, take);
                givenBack++;
            }
        }
        int holdsReleased = 0;
        for (TakeRef hold : participations.staleHolds(activityId, staleAfter)) {
            if (participations.settleExpiredStock(hold.userId(), hold.takeId())) {
                stock.confirm(activityId, hold);
            } else {
                // Does nothing unless Redis counted the unit after all.
                stock.giveBack(activityId, hold);
                holdsReleased++;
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
        return new Result(confirmed, givenBack, holdsReleased, counterDiscarded, remaining);
    }
}
