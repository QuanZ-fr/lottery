package com.lottery.domain.activity;

/**
 * Filters for the activity list. Null filters are ignored; the others must all match.
 *
 * @param page 1-based page number
 */
public record ActivitySearch(Long activityId, String name, String creator, int page, int size) {

    public ActivitySearch {
        if (page < 1 || size < 1 || size > 100) {
            throw new IllegalArgumentException("Page must be 1 or more and size between 1 and 100");
        }
    }

    public long offset() {
        return (long) (page - 1) * size;
    }
}
