package com.lottery.domain.activity;

import java.time.LocalDateTime;

/** Test data. */
final class Activities {

    static final LocalDateTime NOW = LocalDateTime.of(2027, 3, 1, 12, 0);

    private Activities() {}

    static Activity running() {
        return withState(ActivityState.RUNNING);
    }

    static Activity withState(ActivityState state) {
        return new Activity(1L, "Spring draw", "", NOW.minusDays(1), NOW.plusDays(1), 100, 100, 3, 10L, state, "ops");
    }

    static Activity withStock(int surplus) {
        Activity a = running();
        return new Activity(
                a.activityId(),
                a.name(),
                a.description(),
                a.beginTime(),
                a.endTime(),
                a.stockCount(),
                surplus,
                a.takeCount(),
                a.strategyId(),
                a.state(),
                a.creator());
    }
}
