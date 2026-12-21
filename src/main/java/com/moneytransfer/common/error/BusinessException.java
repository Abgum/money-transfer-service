package com.moneytransfer.common.error;

/**
 * A broken business rule. Being a RuntimeException matters: by default Spring rolls back
 * {@code @Transactional} methods only for unchecked exceptions.
 */
public class BusinessException extends RuntimeException {

    private final ErrorCode code;

    public BusinessException(ErrorCode code, String message) {
        super(message);
        this.code = code;
    }

    public ErrorCode code() {
        return code;
    }
}
