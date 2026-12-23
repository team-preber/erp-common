package com.preber.erpcommon.saga.exception;

import com.preber.erpcommon.web.exception.BusinessException;

public class SagaException extends BusinessException {

    public SagaException(SagaErrorCode errorCode) {
        super(errorCode);
    }
}
