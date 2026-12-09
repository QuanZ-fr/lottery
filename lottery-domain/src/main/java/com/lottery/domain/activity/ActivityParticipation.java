package com.lottery.domain.activity;

import com.lottery.domain.activity.ActivityStock.TakeRef;
import com.lottery.domain.shared.ErrorCode;
import com.lottery.domain.shared.IdGenerator;
import com.lottery.domain.shared.LotteryException;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Optional;
import java.util.OptionalInt;

/** Lets a user take part in an activity, which gives one draw. */
public final class ActivityParticipation {

    static final int MAX_REQUEST_KEY_LENGTH = 64;

    private final ActivityRepository activities;
    private final ParticipationRepository participations;
    private final ActivityStock stock;
    private final StockLedger ledger;
    private final IdGenerator ids;
    private final Clock clock;

    public ActivityParticipation(
            ActivityRepository activities,
            ParticipationRepository participations,
            ActivityStock stock,
            StockLedger ledger,
            IdGenerator ids,
            Clock clock) {
        this.activities = activities;
        this.participations = participations;
        this.stock = stock;
        this.ledger = ledger;
        this.ids = ids;
        this.clock = clock;
    }

    /**
     * Returns the participation to draw: the one an earlier request with the same {@code requestKey} took, the
     * user's unfinished unkeyed draw if no key was supplied, or a new one.
     *
     * @param requestKey the client's idempotency key, or {@code null}
     * @throws LotteryException when the activity does not accept the user now, or the key was used elsewhere
     */
    public Participation join(String userId, long activityId, String requestKey) {
        if (requestKey != null) {
            Optional<Participation> earlier = byRequestKey(userId, activityId, requestKey);
            if (earlier.isPresent()) {
                return earlier.get();
            }
        } else {
            Optional<Participation.Resumed> unfinished = participations.findUnfinished(userId, activityId);
            if (unfinished.isPresent()) {
                return unfinished.get();
            }
        }

        Activity activity = activities
                .find(activityId)
                .orElseThrow(() -> new LotteryException(ErrorCode.ACTIVITY_NOT_FOUND, "No activity " + activityId));
        OptionalInt left = participations.participationsLeft(userId, activityId);
        LocalDateTime now = LocalDateTime.now(clock);
        activity.checkOpenForDraw(now, left.orElse(activity.takeCount()));

        TakeRef take = new TakeRef(userId, ids.nextId());
        // Held in the user's database first: a counter rebuilt after Redis lost it still counts this take.
        participations.holdStock(userId, activityId, take.takeId());
        OptionalInt taken;
        try {
            taken = stock.take(activity, take);
        } catch (RuntimeException failure) {
            // Redis may have counted the unit before failing: recovery settles it if so.
            dropHold(take, failure);
            throw failure;
        }
        if (taken.isEmpty()) {
            LotteryException soldOut =
                    new LotteryException(ErrorCode.SOLD_OUT, "Activity " + activityId + " is sold out");
            dropHold(take, soldOut);
            throw soldOut;
        }
        // Redis may grant a unit again after restoring an old counter; the database never has more claims than
        // units. An unknown claim outcome is settled by recovery, which releases claims of unrecorded takes.
        boolean claimed;
        try {
            claimed = ledger.claim(activityId, take);
        } catch (RuntimeException failure) {
            giveBack(activityId, take, failure);
            dropHold(take, failure);
            throw failure;
        }
        if (!claimed) {
            LotteryException soldOut =
                    new LotteryException(ErrorCode.SOLD_OUT, "Activity " + activityId + " is sold out");
            giveBack(activityId, take, soldOut);
            dropHold(take, soldOut);
            throw soldOut;
        }
        int remainingStock = taken.getAsInt();
        int sequence = left.isPresent() ? activity.takeCount() - left.getAsInt() + 1 : 1;
        try {
            participations.record(new NewTake(
                    take.takeId(),
                    userId,
                    activityId,
                    activity.name(),
                    activity.strategyId(),
                    sequence,
                    activity.takeCount(),
                    now,
                    requestKey));
        } catch (LotteryException failure) {
            if (failure.code() == ErrorCode.CONCURRENT_REQUEST) {
                giveBack(activityId, take, failure);
                try {
                    ledger.release(activityId, take);
                } catch (RuntimeException ledgerFailure) {
                    // Recovery releases the claims of takes that were never recorded.
                    failure.addSuppressed(ledgerFailure);
                }
                // Nothing was recorded: a hold left behind would count as used stock in a counter rebuild.
                dropHold(take, failure);
                if (requestKey != null) {
                    Optional<Participation> earlier = byRequestKey(userId, activityId, requestKey);
                    if (earlier.isPresent()) {
                        return earlier.get();
                    }
                }
            }
            throw failure;
        }
        // Unexpected database failures can leave the commit outcome unknown. The stock job checks the shard.
        stock.confirm(activityId, take);
        try {
            ledger.confirm(activityId, take);
        } catch (RuntimeException ledgerFailure) {
            // The participation is recorded; recovery confirms the claim from the user's database.
        }
        return new Participation.Started(take.takeId(), activity.strategyId(), remainingStock);
    }

    /** Best effort: reconciliation gives back units left in flight. */
    private void giveBack(long activityId, TakeRef take, RuntimeException cause) {
        try {
            stock.giveBack(activityId, take);
        } catch (RuntimeException failure) {
            cause.addSuppressed(failure);
        }
    }

    /** Best effort: a hold left behind only counts at a counter rebuild, and recovery then releases it. */
    private void dropHold(TakeRef take, RuntimeException cause) {
        try {
            participations.dropStockHold(take.userId(), take.takeId());
        } catch (RuntimeException failure) {
            cause.addSuppressed(failure);
        }
    }

    private Optional<Participation> byRequestKey(String userId, long activityId, String requestKey) {
        if (requestKey.isBlank() || requestKey.length() > MAX_REQUEST_KEY_LENGTH) {
            throw new LotteryException(
                    ErrorCode.INVALID_REQUEST,
                    "Idempotency key must have 1 to " + MAX_REQUEST_KEY_LENGTH + " characters");
        }
        return participations.findByRequestKey(userId, requestKey).map(take -> {
            if (take.activityId() != activityId) {
                throw new LotteryException(
                        ErrorCode.IDEMPOTENCY_KEY_REUSED,
                        "This idempotency key was used for activity " + take.activityId());
            }
            return take.state() == TakeState.DRAWN
                    ? new Participation.Completed(take.takeId(), take.strategyId())
                    : new Participation.Resumed(take.takeId(), take.strategyId());
        });
    }
}
