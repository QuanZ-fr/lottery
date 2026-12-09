package com.lottery.domain.award;

/** Whether the order's award invoice reached Kafka (outbox state). */
public enum InvoiceState {
    PENDING(0),
    PUBLISHED(1),
    FAILED(2);

    private final int code;

    InvoiceState(int code) {
        this.code = code;
    }

    public int code() {
        return code;
    }
}
