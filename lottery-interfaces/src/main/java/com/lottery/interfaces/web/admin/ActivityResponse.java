package com.lottery.interfaces.web.admin;

import com.lottery.domain.activity.ActivityState;
import java.time.LocalDateTime;

/** An activity as shown to back-office users. {@code remainingStock} can lag a few seconds behind Redis. */
public record ActivityResponse(
        long activityId,
        String name,
        String description,
        LocalDateTime beginTime,
        LocalDateTime endTime,
        int stock,
        int remainingStock,
        int participationsPerUser,
        long strategyId,
        ActivityState state,
        String creator) {}
