package com.lottery.interfaces.web.draw;

import com.lottery.application.draw.DrawOutcome;
import com.lottery.domain.award.Award;
import io.swagger.v3.oas.annotations.media.Schema;

/** Result of one draw. A draw without a prize is a normal outcome, not an error. */
public record DrawResponse(
        @Schema(description = "Activity the user took part in, as a string: ids can exceed JavaScript's safe integers")
        String activityId,

        @Schema(description = "Whether the draw won a prize")
        boolean won,

        @Schema(description = "Prize details, absent when nothing was won")
        Prize prize) {

    public record Prize(String awardId, String type, String name, String content) {

        static Prize of(Award award) {
            return new Prize(award.awardId(), award.type().name(), award.name(), award.content());
        }
    }

    static DrawResponse of(DrawOutcome outcome) {
        return switch (outcome) {
            case DrawOutcome.Won won -> new DrawResponse(String.valueOf(won.activityId()), true, Prize.of(won.award()));
            case DrawOutcome.Lost lost -> new DrawResponse(String.valueOf(lost.activityId()), false, null);
        };
    }
}
