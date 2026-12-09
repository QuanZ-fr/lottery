package com.lottery.domain.strategy;

import java.util.Arrays;

/** When a won prize is granted. Stored as a number in the strategy and on each order. */
public enum GrantType {
    IMMEDIATE(1),
    SCHEDULED(2),
    MANUAL(3);

    private final int code;

    GrantType(int code) {
        this.code = code;
    }

    public int code() {
        return code;
    }

    public static GrantType fromCode(int code) {
        return Arrays.stream(values())
                .filter(type -> type.code == code)
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unknown grant type " + code));
    }
}
