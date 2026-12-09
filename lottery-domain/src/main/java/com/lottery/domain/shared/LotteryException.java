package com.lottery.domain.shared;

/**
 * A request the business rules refuse, such as a draw in a closed activity. Unexpected failures use the
 * standard Java exceptions instead.
 */
public class LotteryException extends RuntimeException {

    private final ErrorCode code;

    public LotteryException(ErrorCode code, String message) {
        super(message);
        this.code = code;
    }

    public ErrorCode code() {
        return code;
    }
}
