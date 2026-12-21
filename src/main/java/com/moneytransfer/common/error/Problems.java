package com.moneytransfer.common.error;

import com.moneytransfer.common.correlation.CorrelationId;
import org.springframework.http.ProblemDetail;

/** Every error response has the same shape (RFC 9457): status, detail, code, correlationId. */
public final class Problems {

    private Problems() {
    }

    public static ProblemDetail of(ErrorCode code, String detail) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(code.status(), detail);
        return decorate(problem, code);
    }

    static ProblemDetail decorate(ProblemDetail problem, ErrorCode code) {
        problem.setProperty("code", code.name());
        problem.setProperty("correlationId", CorrelationId.current());
        return problem;
    }
}
