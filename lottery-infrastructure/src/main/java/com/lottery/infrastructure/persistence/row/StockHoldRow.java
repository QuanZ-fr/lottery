package com.lottery.infrastructure.persistence.row;

/** A {@code participation_stock_guard} row of a take that holds a stock unit and has not recorded it yet. */
public record StockHoldRow(String userId, long takeId) {}
