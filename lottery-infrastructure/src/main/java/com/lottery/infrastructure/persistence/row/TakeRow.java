package com.lottery.infrastructure.persistence.row;

/** The part of a {@code user_take_activity} row needed to resume a participation. */
public record TakeRow(long takeId, long strategyId) {}
