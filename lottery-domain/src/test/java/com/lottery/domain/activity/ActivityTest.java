package com.lottery.domain.activity;

import static com.lottery.domain.activity.Activities.NOW;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.lottery.domain.shared.ErrorCode;
import com.lottery.domain.shared.LotteryException;
import org.junit.jupiter.api.Test;

class ActivityTest {

    @Test
    void runningActivityAcceptsAUserWithParticipationsLeft() {
        assertThatCode(() -> Activities.running().checkOpenForDraw(NOW, 1)).doesNotThrowAnyException();
    }

    @Test
    void refusesWhenNotRunning() {
        assertRefused(Activities.withState(ActivityState.APPROVED), NOW, 1, ErrorCode.ACTIVITY_NOT_RUNNING);
    }

    @Test
    void refusesOutsideItsPeriod() {
        assertRefused(Activities.running(), NOW.plusDays(2), 1, ErrorCode.OUTSIDE_ACTIVITY_PERIOD);
        assertRefused(Activities.running(), NOW.minusDays(2), 1, ErrorCode.OUTSIDE_ACTIVITY_PERIOD);
    }

    @Test
    void refusesWhenSoldOut() {
        assertRefused(Activities.withStock(0), NOW, 1, ErrorCode.SOLD_OUT);
    }

    @Test
    void refusesAUserWithoutParticipationsLeft() {
        assertRefused(Activities.running(), NOW, 0, ErrorCode.NO_PARTICIPATION_LEFT);
    }

    @Test
    void schedulerStartsApprovedActivitiesInTheirPeriodAndClosesEndedOnes() {
        assertThat(Activities.withState(ActivityState.APPROVED).scheduledAction(NOW))
                .contains(ActivityAction.START);
        assertThat(Activities.withState(ActivityState.APPROVED).scheduledAction(NOW.minusDays(2)))
                .isEmpty();
        assertThat(Activities.running().scheduledAction(NOW.plusDays(2))).contains(ActivityAction.CLOSE);
        assertThat(Activities.running().scheduledAction(NOW)).isEmpty();
    }

    private static void assertRefused(Activity activity, java.time.LocalDateTime at, int left, ErrorCode code) {
        assertThatThrownBy(() -> activity.checkOpenForDraw(at, left))
                .isInstanceOfSatisfying(
                        LotteryException.class, e -> assertThat(e.code()).isEqualTo(code));
    }
}
