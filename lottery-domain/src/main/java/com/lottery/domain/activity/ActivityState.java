package com.lottery.domain.activity;

import com.lottery.domain.shared.ErrorCode;
import com.lottery.domain.shared.LotteryException;
import java.util.Arrays;
import java.util.Map;

/**
 * Life cycle of an activity. Each state lists the actions it accepts and the state each one leads to;
 * any other action is refused.
 *
 * <pre>
 * EDITING --submit--> SUBMITTED --approve--> APPROVED --start--> RUNNING --close--> CLOSED --open--> OPENED
 * </pre>
 */
public enum ActivityState {
    EDITING(1),
    SUBMITTED(2),
    APPROVED(4),
    RUNNING(5),
    REJECTED(6),
    CLOSED(7),
    OPENED(8);

    private static final Map<ActivityState, Map<ActivityAction, ActivityState>> TRANSITIONS = Map.of(
            EDITING, Map.of(ActivityAction.SUBMIT, SUBMITTED, ActivityAction.CLOSE, CLOSED),
            SUBMITTED,
                    Map.of(
                            ActivityAction.APPROVE, APPROVED,
                            ActivityAction.REJECT, REJECTED,
                            ActivityAction.WITHDRAW, EDITING),
            APPROVED,
                    Map.of(
                            ActivityAction.START, RUNNING,
                            ActivityAction.REJECT, REJECTED,
                            ActivityAction.CLOSE, CLOSED),
            RUNNING, Map.of(ActivityAction.CLOSE, CLOSED),
            REJECTED, Map.of(ActivityAction.WITHDRAW, EDITING, ActivityAction.CLOSE, CLOSED),
            CLOSED, Map.of(ActivityAction.OPEN, OPENED),
            OPENED, Map.of(ActivityAction.START, RUNNING, ActivityAction.CLOSE, CLOSED));

    private final int code;

    ActivityState(int code) {
        this.code = code;
    }

    /** Value stored in the database. */
    public int code() {
        return code;
    }

    public static ActivityState fromCode(int code) {
        return Arrays.stream(values())
                .filter(state -> state.code == code)
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unknown activity state " + code));
    }

    /**
     * @throws LotteryException with {@link ErrorCode#INVALID_STATE_TRANSITION} when this state does not accept
     *     the action
     */
    public ActivityState after(ActivityAction action) {
        ActivityState next = TRANSITIONS.get(this).get(action);
        if (next == null) {
            throw new LotteryException(
                    ErrorCode.INVALID_STATE_TRANSITION,
                    "Cannot " + action.name().toLowerCase() + " an activity in state " + this);
        }
        return next;
    }
}
