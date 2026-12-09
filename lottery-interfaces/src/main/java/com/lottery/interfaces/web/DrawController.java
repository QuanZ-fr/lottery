package com.lottery.interfaces.web;

import com.lottery.application.process.draw.IActivityDrawProcess;
import com.lottery.application.process.draw.req.DrawProcessReq;
import com.lottery.application.process.draw.res.DrawProcessResult;
import com.lottery.application.process.draw.res.RuleQuantificationCrowdResult;
import com.lottery.common.Constants.ResponseCode;
import com.lottery.domain.rule.model.req.DecisionMatterReq;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.HashMap;

/**
 * Draw endpoints. The user is the subject of the bearer token, never a request field,
 * so a caller cannot draw on someone else's behalf.
 */
@RestController
@RequestMapping("/api/v1")
@Tag(name = "Draws")
@SecurityRequirement(name = "bearer")
public class DrawController {

    private final IActivityDrawProcess draws;
    private final AwardMapper awards;

    public DrawController(IActivityDrawProcess draws, AwardMapper awards) {
        this.draws = draws;
        this.awards = awards;
    }

    @PostMapping("/activities/{activityId}/draws")
    @Operation(summary = "Take part in an activity and draw a prize")
    public DrawResponse draw(@PathVariable @Positive long activityId, @AuthenticationPrincipal Jwt user) {
        return drawIn(activityId, user.getSubject());
    }

    @PostMapping("/draws/quantified")
    @Operation(summary = "Draw in the activity the rule tree selects for the user's profile")
    public DrawResponse quantifiedDraw(@Valid @RequestBody QuantifiedDrawRequest request,
                                       @AuthenticationPrincipal Jwt user) {
        RuleQuantificationCrowdResult match = draws.doRuleQuantificationCrowd(
                new DecisionMatterReq(user.getSubject(), request.treeId(), new HashMap<>(request.attributes())));
        if (!ResponseCode.SUCCESS.getCode().equals(match.getCode())) {
            throw new DrawRejectedException(ResponseCode.RULE_ERR.getCode(), ResponseCode.RULE_ERR.getInfo());
        }
        return drawIn(match.getActivityId(), user.getSubject());
    }

    private DrawResponse drawIn(long activityId, String userId) {
        DrawProcessResult result = draws.doDrawProcess(new DrawProcessReq(userId, activityId));
        if (ResponseCode.LOSING_DRAW.getCode().equals(result.getCode())) {
            return DrawResponse.lost(activityId);
        }
        if (!ResponseCode.SUCCESS.getCode().equals(result.getCode())) {
            throw new DrawRejectedException(result.getCode(), result.getInfo());
        }
        return new DrawResponse(activityId, true, awards.toAward(result.getDrawAwardVO()));
    }
}
