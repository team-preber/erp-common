package com.preber.erpcommon.redis.lock;

import com.preber.erpcommon.web.exception.ErrorCode;
import org.springframework.http.HttpStatus;

public enum LockErrorCode implements ErrorCode {
    LOCK_CONFLICT(HttpStatus.CONFLICT, "LOCK_CONFLICT", "다른 요청을 처리하고 있습니다. 잠시 후 다시 시도해 주세요."),
    LOCK_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "LOCK_UNAVAILABLE", "일시적인 오류로 요청을 처리하지 못했습니다. 잠시 후 다시 시도해 주세요.");

    private final HttpStatus status;
    private final String code;
    private final String message;

    LockErrorCode(HttpStatus status, String code, String message) {
        this.status = status;
        this.code = code;
        this.message = message;
    }

    @Override
    public HttpStatus getStatus() {
        return status;
    }

    @Override
    public String getCode() {
        return code;
    }

    @Override
    public String getMessage() {
        return message;
    }
}
