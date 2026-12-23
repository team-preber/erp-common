package com.preber.erpcommon.saga.exception;

import com.preber.erpcommon.web.exception.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum SagaErrorCode implements ErrorCode {
    SAGA_ALREADY_ACTIVE(HttpStatus.CONFLICT, "SAGA_ALREADY_ACTIVE", "이미 처리 중인 요청입니다.");

    private final HttpStatus status;
    private final String code;
    private final String message;
}
