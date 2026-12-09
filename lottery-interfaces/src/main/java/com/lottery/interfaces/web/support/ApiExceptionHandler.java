package com.lottery.interfaces.web.support;

import com.lottery.domain.shared.LotteryException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Turns errors of the controllers into RFC 9457 problem details with a stable {@code code} property:
 *
 * <ul>
 *   <li>{@link LotteryException}: the client's request (400) or a business rule (404, 409, 422);
 *   <li>malformed requests detected by Spring (bad JSON, failed bean validation...): 400, by the base class;
 *   <li>anything else, including corrupt data and unavailable systems: 500, logged, with no details sent.
 * </ul>
 */
@RestControllerAdvice(basePackages = "com.lottery.interfaces")
public class ApiExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    @ExceptionHandler(LotteryException.class)
    ProblemDetail refused(LotteryException e) {
        HttpStatus status =
                switch (e.code().category()) {
                    case INVALID -> HttpStatus.BAD_REQUEST;
                    case NOT_FOUND -> HttpStatus.NOT_FOUND;
                    case CONFLICT -> HttpStatus.CONFLICT;
                    case REJECTED -> HttpStatus.UNPROCESSABLE_CONTENT;
                };
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, e.getMessage());
        problem.setTitle("Request refused");
        problem.setProperty("code", e.code().name());
        return problem;
    }

    @ExceptionHandler(RuntimeException.class)
    ProblemDetail unexpected(RuntimeException e) {
        log.error("Request failed", e);
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.INTERNAL_SERVER_ERROR, "Unexpected error");
        problem.setProperty("code", "INTERNAL_ERROR");
        return problem;
    }
}
