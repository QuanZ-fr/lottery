package com.lottery.interfaces.web.draw;

import com.lottery.application.draw.DrawService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Draw endpoints. The user is the subject of the bearer token, never a request field, so a caller cannot draw
 * on someone else's behalf.
 *
 * <p>Clients should send an {@code Idempotency-Key} header, unique per draw attempt: retrying after a timeout
 * with the same key returns the first result instead of using another participation.
 */
@RestController
@RequestMapping("/api/v1")
@Tag(name = "Draws")
@SecurityRequirement(name = "bearer")
public class DrawController {

    private static final String IDEMPOTENCY_KEY = "Unique per draw attempt, for example a UUID (at most 64"
            + " characters). A retry with the same key returns the first result.";

    private final DrawService draws;

    public DrawController(DrawService draws) {
        this.draws = draws;
    }

    @PostMapping("/activities/{activityId}/draws")
    @Operation(summary = "Take part in an activity and draw a prize")
    public DrawResponse draw(
            @PathVariable @Positive long activityId,
            @Parameter(description = IDEMPOTENCY_KEY) @RequestHeader(name = "Idempotency-Key", required = false)
                    String requestKey,
            @AuthenticationPrincipal Jwt user) {
        return DrawResponse.of(draws.draw(user.getSubject(), activityId, requestKey));
    }

    /**
     * The profile comes from the client, so it only recommends which activity to draw in. It is not an
     * eligibility check: the activity's own rules (period, stock, participations per user) apply as for a direct
     * draw, which stays possible.
     */
    @PostMapping("/draws/profile")
    @Operation(summary = "Draw in the activity the rule tree recommends for the user's profile")
    public DrawResponse drawForProfile(
            @Valid @RequestBody ProfileDrawRequest request,
            @Parameter(description = IDEMPOTENCY_KEY) @RequestHeader(name = "Idempotency-Key", required = false)
                    String requestKey,
            @AuthenticationPrincipal Jwt user) {
        return DrawResponse.of(
                draws.drawForProfile(user.getSubject(), request.treeId(), request.profile(), requestKey));
    }
}
