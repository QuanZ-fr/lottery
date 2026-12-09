package com.lottery.interfaces.web.admin;

import com.lottery.domain.activity.ActivityState;
import java.time.OffsetDateTime;

/**
 * An activity as shown to back-office users. Ids are strings (JavaScript cannot hold every 64-bit id as a
 * number) and times are UTC with their offset. {@code remainingStock} is refreshed about every minute.
 */
public record ActivityResponse(
        String activityId,
        String name,
        String description,
        OffsetDateTime beginTime,
        OffsetDateTime endTime,
        int stock,
        int remainingStock,
        int participationsPerUser,
        String strategyId,
        ActivityState state,
        String creator) {}
