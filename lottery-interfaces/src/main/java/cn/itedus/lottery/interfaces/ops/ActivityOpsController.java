package cn.itedus.lottery.interfaces.ops;

import cn.itedus.lottery.application.process.deploy.IActivityDeployProcess;
import cn.itedus.lottery.domain.activity.model.aggregates.ActivityInfoLimitPageRich;
import cn.itedus.lottery.domain.activity.model.req.ActivityInfoLimitPageReq;
import cn.itedus.lottery.domain.activity.model.vo.ActivityVO;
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

import javax.servlet.http.HttpServletRequest;
import java.net.URI;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

@RestController
@RequestMapping("/ops")
@ConditionalOnProperty(name = "lottery.ops.enabled", havingValue = "true")
public class ActivityOpsController {

    private static final int MAX_PAGE_SIZE = 100;
    private static final int MAX_FILTER_LENGTH = 64;

    private final IActivityDeployProcess activities;

    public ActivityOpsController(IActivityDeployProcess activities) {
        this.activities = activities;
    }

    @GetMapping
    public ResponseEntity<Void> redirectToIndex(HttpServletRequest request) {
        return ResponseEntity.status(HttpStatus.FOUND)
                .location(URI.create(request.getContextPath() + "/ops/")).build();
    }

    @GetMapping(value = "/", produces = MediaType.TEXT_HTML_VALUE)
    public ResponseEntity<Resource> index() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(new ClassPathResource("lottery-ops/index.html"));
    }

    @GetMapping("/api/activities")
    public ActivityPage list(@RequestParam(defaultValue = "1") int page,
                             @RequestParam(defaultValue = "20") int size,
                             @RequestParam(required = false) Long activityId,
                             @RequestParam(required = false) String activityName,
                             @RequestParam(required = false) String creator) {
        if (page < 1 || size < 1 || size > MAX_PAGE_SIZE
                || (long) (page - 1) * size > Integer.MAX_VALUE
                || (activityId != null && activityId < 1)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid page, page size or activity ID");
        }

        ActivityInfoLimitPageReq request = new ActivityInfoLimitPageReq(page, size);
        request.setActivityId(activityId);
        request.setActivityName(filter(activityName));
        request.setCreator(filter(creator));

        ActivityInfoLimitPageRich result = activities.queryActivityInfoLimitPage(request);
        List<ActivityRow> rows = new ArrayList<>();
        for (ActivityVO activity : result.getActivityVOList()) {
            rows.add(new ActivityRow(activity));
        }
        return new ActivityPage(result.getCount(), rows);
    }

    private String filter(String input) {
        if (input == null || input.trim().isEmpty()) {
            return null;
        }
        String value = input.trim();
        if (value.length() > MAX_FILTER_LENGTH) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Filter is too long");
        }
        return value;
    }

    public static final class ActivityPage {
        public final long total;
        public final List<ActivityRow> rows;

        ActivityPage(long total, List<ActivityRow> rows) {
            this.total = total;
            this.rows = rows;
        }
    }

    public static final class ActivityRow {
        public final String activityId;
        public final String activityName;
        public final String creator;
        public final Integer state;
        public final Integer stockCount;
        public final Integer stockSurplusCount;
        public final Date beginDateTime;
        public final Date endDateTime;

        ActivityRow(ActivityVO activity) {
            this.activityId = activity.getActivityId().toString();
            this.activityName = activity.getActivityName();
            this.creator = activity.getCreator();
            this.state = activity.getState();
            this.stockCount = activity.getStockCount();
            this.stockSurplusCount = activity.getStockSurplusCount();
            this.beginDateTime = activity.getBeginDateTime();
            this.endDateTime = activity.getEndDateTime();
        }
    }
}
