package com.lottery.domain.activity;

import com.lottery.domain.activity.ActivityStock.TakeRef;
import java.util.List;

/**
 * Stock of an activity used according to the user databases: participations recorded, plus takes that hold a
 * unit but have not recorded their participation yet (in progress, or stopped before recovery settled them).
 */
public record StockUsage(long recorded, List<TakeRef> held) {

    public StockUsage {
        held = List.copyOf(held);
    }

    public long used() {
        return recorded + held.size();
    }
}
