package com.lottery.domain.shared;

/**
 * Business errors reported to clients. The category decides how the API answers (404, 409 or 422).
 */
public enum ErrorCode {
    ACTIVITY_NOT_FOUND(Category.NOT_FOUND),
    STRATEGY_NOT_FOUND(Category.NOT_FOUND),
    AWARD_NOT_FOUND(Category.NOT_FOUND),
    RULE_TREE_NOT_FOUND(Category.NOT_FOUND),
    ACTIVITY_NOT_RUNNING(Category.REJECTED),
    OUTSIDE_ACTIVITY_PERIOD(Category.REJECTED),
    NO_PARTICIPATION_LEFT(Category.REJECTED),
    NO_MATCHING_ACTIVITY(Category.REJECTED),
    INVALID_ACTIVITY(Category.REJECTED),
    SOLD_OUT(Category.CONFLICT),
    CONCURRENT_REQUEST(Category.CONFLICT),
    INVALID_STATE_TRANSITION(Category.CONFLICT),
    DUPLICATE_ACTIVITY(Category.CONFLICT);

    public enum Category {
        NOT_FOUND,
        CONFLICT,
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
