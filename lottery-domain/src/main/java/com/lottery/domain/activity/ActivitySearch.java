package com.lottery.domain.activity;

import com.lottery.domain.shared.ErrorCode;
import com.lottery.domain.shared.LotteryException;

/**
 * Filters for the activity list, shared by every entry point. Text filters are trimmed and blank ones ignored;
 * the given filters must all match.
 *
 * @param page 1-based page number
 * @throws LotteryException with {@link ErrorCode#INVALID_REQUEST} for an invalid filter or page
 */
public record ActivitySearch(Long activityId, String name, String creator, int page, int size) {

    public static final int MAX_PAGE_SIZE = 100;
    public static final int MAX_FILTER_LENGTH = 64;

    public ActivitySearch {
        name = filter("name", name);
        creator = filter("creator", creator);
        require(activityId == null || activityId > 0, "Activity id must be positive");
        require(page >= 1, "Page must be 1 or more");
        require(size >= 1 && size <= MAX_PAGE_SIZE, "Page size must be between 1 and " + MAX_PAGE_SIZE);
    }

    public long offset() {
        return (long) (page - 1) * size;
    }

    private static String filter(String field, String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String trimmed = value.strip();
        require(trimmed.length() <= MAX_FILTER_LENGTH, "Filter " + field + " is longer than " + MAX_FILTER_LENGTH);
        return trimmed;
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new LotteryException(ErrorCode.INVALID_REQUEST, message);
        }
    }
}
