package com.lottery.interfaces.web;

import com.lottery.common.Constants.ResponseCode;
import org.springframework.http.HttpStatus;

/**
 * A draw the business rules refused, such as an inactive activity or exhausted stock.
 */
public class DrawRejectedException extends RuntimeException {

    private final String code;
    private final HttpStatus status;

    public DrawRejectedException(String code, String message) {
        super(message);
        this.code = code;
        this.status = statusFor(code);
    }

    public String code() {
        return code;
    }

    public HttpStatus status() {
        return status;
    }

    private static HttpStatus statusFor(String code) {
        if (ResponseCode.OUT_OF_STOCK.getCode().equals(code) || ResponseCode.ERR_TOKEN.getCode().equals(code)
                || ResponseCode.NO_UPDATE.getCode().equals(code) || ResponseCode.INDEX_DUP.getCode().equals(code)) {
            return HttpStatus.CONFLICT;
        }
        return HttpStatus.UNPROCESSABLE_CONTENT;
    }
}
