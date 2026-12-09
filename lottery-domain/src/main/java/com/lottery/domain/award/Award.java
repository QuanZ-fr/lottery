package com.lottery.domain.award;

/** A prize that can be won. */
public record Award(String awardId, AwardType type, String name, String content) {}
