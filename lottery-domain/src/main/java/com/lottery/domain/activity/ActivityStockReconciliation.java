package com.lottery.domain.activity;

import com.lottery.domain.activity.ActivityStock.TakeRef;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

/**
 * Repairs what the live stock counter cannot repair itself:
 *
 * <ul>
 *   <li>units left in flight by a process that stopped between taking the unit and recording the participation:
 *       confirmed if the participation exists, given back otherwise;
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
    public record Result(int confirmed, int givenBack, int remainingStock) {}

    public Result reconcile(Activity activity) {
        long activityId = activity.activityId();
        int confirmed = 0;
        int givenBack = 0;
        Instant staleBefore = clock.instant().minus(staleAfter);
        for (TakeRef take : stock.inFlightSince(activityId, staleBefore)) {
            if (participations.takeState(take.userId(), take.takeId()).isPresent()) {
                stock.confirm(activityId, take);
                confirmed++;
            } else {
                stock.giveBack(activityId, take);
                givenBack++;
            }
        }
        long used = participations.countTakes(activityId);
        int remaining = (int) Math.max(0, activity.stockCount() - used);
        activities.storeStockSurplus(activityId, remaining);
        return new Result(confirmed, givenBack, remaining);
    }
}
