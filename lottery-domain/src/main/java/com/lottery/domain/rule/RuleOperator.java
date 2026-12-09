package com.lottery.domain.rule;

import java.math.BigDecimal;
import java.util.Arrays;

/** Comparison of a user fact with the limit of a rule line. Numbers are compared as decimals. */
public enum RuleOperator {
    EQUAL(1),
    GREATER(2),
    LESS(3),
    GREATER_OR_EQUAL(4),
    LESS_OR_EQUAL(5);

    private final int code;

    RuleOperator(int code) {
        this.code = code;
    }

    public static RuleOperator fromCode(int code) {
        return Arrays.stream(values())
                .filter(operator -> operator.code == code)
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unknown rule operator " + code));
    }

    public boolean test(String fact, String limit) {
        if (this == EQUAL) {
            return fact.equals(limit);
        }
        int comparison;
        try {
            comparison = new BigDecimal(fact).compareTo(new BigDecimal(limit));
        } catch (NumberFormatException e) {
            return false;
        }
        return switch (this) {
            case GREATER -> comparison > 0;
            case LESS -> comparison < 0;
            case GREATER_OR_EQUAL -> comparison >= 0;
            case LESS_OR_EQUAL -> comparison <= 0;
            case EQUAL -> throw new AssertionError("handled above");
        };
    }
}
