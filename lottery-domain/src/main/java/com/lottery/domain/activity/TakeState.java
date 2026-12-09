package com.lottery.domain.activity;

/** State of a recorded participation. */
public enum TakeState {
    /** Taken; its draw has not finished. */
    UNFINISHED,
    /** Drawn, whether it won or not. */
    DRAWN
}
