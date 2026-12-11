package com.preber.erpcommon.web.exception;

public class CommonException extends BusinessException {

    public CommonException(CommonErrorCode errorCode) {
        super(errorCode);
    }
}
