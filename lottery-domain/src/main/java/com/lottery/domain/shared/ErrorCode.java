package com.lottery.domain.shared;

/**
 * Errors reported to clients. The category decides how the API answers (400, 404, 409 or 422). Problems that are
 * not the client's fault (corrupt data, unavailable systems) are not error codes: they surface as 500.
 */
public enum ErrorCode {
    INVALID_REQUEST(Category.INVALID),
    ACTIVITY_NOT_FOUND(Category.NOT_FOUND),
    STRATEGY_NOT_FOUND(Category.NOT_FOUND),
    AWARD_NOT_FOUND(Category.NOT_FOUND),
    RULE_TREE_NOT_FOUND(Category.NOT_FOUND),
    ORDER_NOT_FOUND(Category.NOT_FOUND),
    ACTIVITY_NOT_RUNNING(Category.REJECTED),
    OUTSIDE_ACTIVITY_PERIOD(Category.REJECTED),
    NO_PARTICIPATION_LEFT(Category.REJECTED),
    NO_MATCHING_ACTIVITY(Category.REJECTED),
    INVALID_ACTIVITY(Category.REJECTED),
    INVALID_ORDER(Category.REJECTED),
    IDEMPOTENCY_KEY_REUSED(Category.REJECTED),
    SOLD_OUT(Category.CONFLICT),
    CONCURRENT_REQUEST(Category.CONFLICT),
    INVALID_STATE_TRANSITION(Category.CONFLICT),
    DUPLICATE_ACTIVITY(Category.CONFLICT),
    ORDER_NOT_HELD(Category.CONFLICT);

    public enum Category {
        /** Malformed input (400). */
        INVALID,
        NOT_FOUND,
        CONFLICT,
        /** Well-formed but refused by a business rule (422). */
        REJECTED
    }

    private final Category category;

    ErrorCode(Category category) {
        this.category = category;
    }

    public Category category() {
        return category;
    }
}
