package com.lottery.infrastructure.persistence.row;

import java.time.LocalDateTime;

/** Row of {@code strategy}. */
public record StrategyRow(
        long strategyId, String strategyDesc, int strategyMode, int grantType, LocalDateTime grantDate) {}
