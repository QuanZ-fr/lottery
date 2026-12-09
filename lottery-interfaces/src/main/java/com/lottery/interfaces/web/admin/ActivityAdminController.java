package com.lottery.interfaces.web.admin;

import com.lottery.application.activity.ActivityAdminService;
import com.lottery.domain.activity.Activity;
import com.lottery.domain.activity.ActivityAction;
import com.lottery.domain.activity.ActivitySearch;
import com.lottery.domain.activity.ActivityState;
import com.lottery.domain.shared.ErrorCode;
import com.lottery.domain.shared.LotteryException;
import com.lottery.domain.shared.Page;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import java.net.URI;
import java.util.List;
import java.util.Locale;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Back-office API to create activities and move them through review. Needs the {@code lottery-admin} role. */
@RestController
@RequestMapping("/api/v1/admin/activities")
@Tag(name = "Activity administration")
@SecurityRequirement(name = "bearer")
public class ActivityAdminController {

    private final ActivityAdminService activities;
    private final ActivityApiMapper mapper;

    public ActivityAdminController(ActivityAdminService activities, ActivityApiMapper mapper) {
        this.activities = activities;
        this.mapper = mapper;
    }

    @PostMapping
    @Operation(summary = "Create an activity in state EDITING")
    public ResponseEntity<ActivityResponse> create(
            @Valid @RequestBody CreateActivityRequest request, @AuthenticationPrincipal Jwt user) {
        Activity created = activities.create(request.toNewActivity(user.getSubject()));
        return ResponseEntity.created(URI.create("/api/v1/admin/activities/" + created.activityId()))
                .body(mapper.toResponse(created));
    }

    @GetMapping("/{activityId}")
    @Operation(summary = "Get one activity")
    public ActivityResponse get(@PathVariable @Positive long activityId) {
        return mapper.toResponse(activities.find(activityId));
    }

    @GetMapping
    @Operation(summary = "Search activities; all given filters must match")
    public PageResponse<ActivityResponse> search(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) Long activityId,
            @RequestParam(required = false) String name,
            @RequestParam(required = false) String creator) {
        // ActivitySearch checks the filters, with the same rules as the operations page.
        Page<Activity> result = activities.search(new ActivitySearch(activityId, name, creator, page, size));
        return new PageResponse<>(
                result.total(), result.items().stream().map(mapper::toResponse).toList());
    }

    @PostMapping("/{activityId}/actions/{action}")
    @Operation(summary = "Apply a life cycle action: submit, approve, reject, withdraw, start, close or open")
    public StateResponse apply(
            @PathVariable @Positive long activityId, @PathVariable String action, @AuthenticationPrincipal Jwt user) {
        ActivityState state = activities.apply(activityId, parse(action), user.getSubject());
        return new StateResponse(String.valueOf(activityId), state);
    }

    /** Ids are strings in responses: JavaScript clients cannot hold every 64-bit id as a number. */
    public record StateResponse(String activityId, ActivityState state) {}

    public record PageResponse<T>(long total, List<T> items) {}

    private static ActivityAction parse(String action) {
        try {
            return ActivityAction.valueOf(action.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new LotteryException(ErrorCode.INVALID_REQUEST, "Unknown action " + action);
        }
    }
}
