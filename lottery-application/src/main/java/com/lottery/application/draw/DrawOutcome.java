package com.lottery.application.draw;

import com.lottery.domain.award.Award;

/** Result of a draw. Winning nothing is a normal outcome, not an error. */
public sealed interface DrawOutcome {

    long activityId();

    record Won(long activityId, Award award) implements DrawOutcome {}

    record Lost(long activityId) implements DrawOutcome {}
}
