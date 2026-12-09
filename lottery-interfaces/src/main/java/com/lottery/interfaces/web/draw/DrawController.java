package com.lottery.interfaces.web.draw;

import com.lottery.application.draw.DrawService;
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

/**
 * Draw endpoints. The user is the subject of the bearer token, never a request field, so a caller cannot draw
 * on someone else's behalf.
 */
@RestController
@RequestMapping("/api/v1")
@Tag(name = "Draws")
@SecurityRequirement(name = "bearer")
public class DrawController {

    private final DrawService draws;

    public DrawController(DrawService draws) {
        this.draws = draws;
    }

    @PostMapping("/activities/{activityId}/draws")
    @Operation(summary = "Take part in an activity and draw a prize")
    public DrawResponse draw(@PathVariable @Positive long activityId, @AuthenticationPrincipal Jwt user) {
        return DrawResponse.of(draws.draw(user.getSubject(), activityId));
    }

    @PostMapping("/draws/profile")
    @Operation(summary = "Draw in the activity the rule tree selects for the user's profile")
    public DrawResponse drawForProfile(
            @Valid @RequestBody ProfileDrawRequest request, @AuthenticationPrincipal Jwt user) {
        return DrawResponse.of(draws.drawForProfile(user.getSubject(), request.treeId(), request.profile()));
    }
}
