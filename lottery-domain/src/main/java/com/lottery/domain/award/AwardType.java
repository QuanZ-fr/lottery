package com.lottery.domain.award;

import java.util.Arrays;

/** Kinds of prize. Every kind except a plain description is sent to the prize provider. */
public enum AwardType {
    DESCRIPTION(1, false),
    REDEEM_CODE(2, true),
    COUPON(3, true),
    PHYSICAL(4, true);

    private final int code;
    private final boolean delivered;

    AwardType(int code, boolean delivered) {
        this.code = code;
        this.delivered = delivered;
    }

    public int code() {
        return code;
    }

    public boolean needsDelivery() {
        return delivered;
    }

    public static AwardType fromCode(int code) {
        return Arrays.stream(values())
                .filter(type -> type.code == code)
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unknown award type " + code));
    }
}
