package com.lottery.interfaces.web;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Result of one draw. A draw without a prize is a normal outcome, not an error.
 */
public record DrawResponse(
        @Schema(description = "Activity the user took part in") long activityId,
        @Schema(description = "Whether the draw won a prize") boolean won,
        @Schema(description = "Prize details, absent when nothing was won") Award award) {

    public record Award(String awardId, Integer awardType, String awardName, String awardContent) {
    }

    static DrawResponse lost(long activityId) {
        return new DrawResponse(activityId, false, null);
    }
}
