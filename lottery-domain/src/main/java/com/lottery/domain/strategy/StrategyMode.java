package com.lottery.domain.strategy;

import java.util.Arrays;

/** How award probabilities behave when some awards are out of stock. */
public enum StrategyMode {
    /** Each award keeps its own probability; drawing an unavailable award wins nothing. */
    SINGLE(1),
    /** Probabilities are spread again over the available awards, so a draw always wins if any is left. */
    OVERALL(2);

    private final int code;

    StrategyMode(int code) {
        this.code = code;
    }

    public int code() {
        return code;
    }

    public static StrategyMode fromCode(int code) {
        return Arrays.stream(values())
                .filter(mode -> mode.code == code)
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unknown strategy mode " + code));
    }
}
