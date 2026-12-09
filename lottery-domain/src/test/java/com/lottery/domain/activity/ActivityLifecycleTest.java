package com.lottery.domain.activity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.lottery.domain.shared.ErrorCode;
import com.lottery.domain.shared.LotteryException;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class ActivityLifecycleTest {

    private final ActivityRepository activities = mock(ActivityRepository.class);
    private final ActivityLifecycle lifecycle = new ActivityLifecycle(activities);

    @Test
    void appliesTheActionWithACompareAndSet() {
        when(activities.find(1L)).thenReturn(Optional.of(Activities.withState(ActivityState.SUBMITTED)));
        when(activities.changeState(1L, ActivityState.SUBMITTED, ActivityState.APPROVED))
                .thenReturn(true);

        assertThat(lifecycle.apply(1L, ActivityAction.APPROVE)).isEqualTo(ActivityState.APPROVED);
    }

    @Test
    void concurrentChangeIsReported() {
        when(activities.find(1L)).thenReturn(Optional.of(Activities.withState(ActivityState.SUBMITTED)));
        when(activities.changeState(1L, ActivityState.SUBMITTED, ActivityState.APPROVED))
                .thenReturn(false);

        assertThatThrownBy(() -> lifecycle.apply(1L, ActivityAction.APPROVE))
                .isInstanceOfSatisfying(
                        LotteryException.class, e -> assertThat(e.code()).isEqualTo(ErrorCode.CONCURRENT_REQUEST));
    }
}
