package com.lottery.domain.activity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.lottery.domain.shared.ErrorCode;
import com.lottery.domain.shared.LotteryException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

class ActivityStateTest {

    @ParameterizedTest
    @CsvSource({
        "EDITING, SUBMIT, SUBMITTED",
        "EDITING, CLOSE, CLOSED",
        "SUBMITTED, APPROVE, APPROVED",
        "SUBMITTED, REJECT, REJECTED",
        "SUBMITTED, WITHDRAW, EDITING",
        "APPROVED, START, RUNNING",
        "APPROVED, REJECT, REJECTED",
        "RUNNING, CLOSE, CLOSED",
        "REJECTED, WITHDRAW, EDITING",
        "CLOSED, OPEN, OPENED",
        "OPENED, START, RUNNING",
    })
    void allowedTransitions(ActivityState from, ActivityAction action, ActivityState to) {
        assertThat(from.after(action)).isEqualTo(to);
    }

    @ParameterizedTest
    @CsvSource({"EDITING, APPROVE", "SUBMITTED, START", "RUNNING, APPROVE", "RUNNING, SUBMIT", "CLOSED, START"})
    void refusedTransitions(ActivityState from, ActivityAction action) {
        assertThatThrownBy(() -> from.after(action))
                .isInstanceOfSatisfying(LotteryException.class, e -> assertThat(e.code())
                        .isEqualTo(ErrorCode.INVALID_STATE_TRANSITION));
    }

    @ParameterizedTest
    @EnumSource(ActivityState.class)
    void codesRoundTrip(ActivityState state) {
        assertThat(ActivityState.fromCode(state.code())).isEqualTo(state);
    }

    @Test
    void unknownCodeIsRejected() {
        assertThatThrownBy(() -> ActivityState.fromCode(3)).isInstanceOf(IllegalArgumentException.class);
    }
}
