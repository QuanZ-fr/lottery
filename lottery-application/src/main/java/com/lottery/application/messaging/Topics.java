package com.lottery.application.messaging;

/** Kafka topics. Failed messages go to the same name with {@code .DLT} appended. */
public final class Topics {

    /** Won prizes waiting for delivery, keyed by order id. */
    public static final String INVOICES = "lottery.invoices";

    /** New participations, used to sync the stored activity stock, keyed by activity id. */
    public static final String PARTICIPATIONS = "lottery.participations";

    static final String LEGACY_INVOICES = "lottery_invoice";
    static final String LEGACY_PARTICIPATIONS = "lottery_activity_partake";

    private Topics() {}
}
