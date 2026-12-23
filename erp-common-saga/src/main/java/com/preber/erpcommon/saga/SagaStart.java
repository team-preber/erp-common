package com.preber.erpcommon.saga;

import java.time.Duration;

/**
 * 새 Saga를 시작할 때 필요한 값.
 *
 * @param context 복구에 필요한 최소 업무 데이터. JSON으로 저장하며 없으면 null
 * @param timeout 결과를 확인하러 갈 때까지 기다리는 시간. 기한이 없으면 null
 */
public record SagaStart(String sagaType, String aggregateType, Long aggregateId, String firstStep, Object context,
                        Duration timeout) {
}
