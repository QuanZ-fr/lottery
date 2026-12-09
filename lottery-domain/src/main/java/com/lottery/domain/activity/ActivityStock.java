package com.lottery.domain.activity;

import java.util.OptionalInt;

/** Live participation counter of each activity, shared by all instances. */
public interface ActivityStock {

    /** Takes one participation; returns the number left, or empty when the activity is sold out. */
    OptionalInt take(Activity activity);

    /** Returns a participation taken by {@link #take} whose recording failed. */
    void giveBack(long activityId);
}
