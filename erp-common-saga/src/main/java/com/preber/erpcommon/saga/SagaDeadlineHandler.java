package com.preber.erpcommon.saga;

/**
 * 기한이 지난 Saga를 확인한다. 기한 초과는 실패가 아니라 결과를 아직 모른다는 뜻이다.
 * 참여 서비스에 실제로 반영됐는지 먼저 확인하고, 확인된 결과로만 Saga와 업무 상태를 바꿔야 한다.
 */
public interface SagaDeadlineHandler {

    String sagaType();

    // 트랜잭션 밖에서 호출된다. recheck-interval 안에 끝나지 않으면 다른 인스턴스가 같은 Saga를 확인할 수 있다.
    // 예외를 던지면 다음 확인 시각에 다시 호출된다.
    void onDeadline(SagaInstance saga);
}
