package com.lottery.interfaces.ops;

import com.lottery.application.activity.ActivityAdminService;
import com.lottery.domain.activity.Activity;
import com.lottery.domain.activity.ActivitySearch;
import com.lottery.domain.shared.Page;
import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** Read-only activity search for operators, served under {@code /ops} with its own login. */
@RestController
@RequestMapping("/ops")
@ConditionalOnProperty(name = "lottery.ops.enabled", havingValue = "true")
public class ActivityOpsController {

    private static final int MAX_PAGE_SIZE = 100;
    private static final int MAX_FILTER_LENGTH = 64;

    private final ActivityAdminService activities;

    public ActivityOpsController(ActivityAdminService activities) {
        this.activities = activities;
    }

    @GetMapping
    public ResponseEntity<Void> redirectToIndex(HttpServletRequest request) {
        return ResponseEntity.status(HttpStatus.FOUND)
                .location(URI.create(request.getContextPath() + "/ops/"))
                .build();
    }

    @GetMapping(value = "/", produces = MediaType.TEXT_HTML_VALUE)
    public ResponseEntity<Resource> index() {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(new ClassPathResource("lottery-ops/index.html"));
    }

    @GetMapping("/api/activities")
    public ActivityPage list(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) Long activityId,
            @RequestParam(required = false) String activityName,
            @RequestParam(required = false) String creator) {
        if (page < 1 || size < 1 || size > MAX_PAGE_SIZE || (activityId != null && activityId < 1)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid page, page size or activity ID");
        }
        Page<Activity> result =
                activities.search(new ActivitySearch(activityId, filter(activityName), filter(creator), page, size));
        return new ActivityPage(
                result.total(), result.items().stream().map(ActivityRow::of).toList());
    }

    private static String filter(String input) {
        if (input == null || input.isBlank()) {
            return null;
        }
        String value = input.trim();
        if (value.length() > MAX_FILTER_LENGTH) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Filter is too long");
        }
        return value;
    }

    public record ActivityPage(long total, List<ActivityRow> rows) {}

    /** Ids are strings so that the browser shows ids above JavaScript's safe integer range exactly. */
    public record ActivityRow(
            String activityId,
            String activityName,
            String creator,
            int state,
            int stockCount,
            int stockSurplusCount,
            LocalDateTime beginDateTime,
            LocalDateTime endDateTime) {

        static ActivityRow of(Activity activity) {
            return new ActivityRow(
                    String.valueOf(activity.activityId()),
                    activity.name(),
                    activity.creator(),
                    activity.state().code(),
                    activity.stockCount(),
                    activity.stockSurplusCount(),
                    activity.beginTime(),
                    activity.endTime());
        }
    }
}
