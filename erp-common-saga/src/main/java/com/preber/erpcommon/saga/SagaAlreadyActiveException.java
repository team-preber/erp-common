package com.preber.erpcommon.saga;

/**
 * 같은 업무 대상에 진행 중인 Saga가 이미 있다.
 */
public class SagaAlreadyActiveException extends RuntimeException {

    public SagaAlreadyActiveException(SagaStart start) {
        super("이미 진행 중인 Saga가 있습니다. sagaType=" + start.sagaType() + ", aggregateType="
                + start.aggregateType() + ", aggregateId=" + start.aggregateId());
    }
}
