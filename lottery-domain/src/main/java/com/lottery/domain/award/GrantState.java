package com.lottery.domain.award;

/** Delivery state of an order, stored as a number. */
public enum GrantState {
    /** Delivered automatically once due: at once, or at the strategy's grant date. */
    WAITING(0),
    DELIVERED(1),
    /**
     * Waiting for an operator: the strategy grants prizes by hand, or automatic delivery gave up after its
     * resends (for example the provider no longer knows the award). Released through the admin API.
     */
    HELD(2);

    private final int code;

    GrantState(int code) {
        this.code = code;
    }

    public int code() {
        return code;
    }
}
