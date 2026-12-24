package com.preber.erpcommon.saga;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("erp.saga")
public record SagaProperties(@DefaultValue Deadline deadline) {

    /**
     * @param enabled         기한이 지난 Saga를 확인할지 여부
     * @param pollInterval    기한이 지난 Saga를 찾는 주기
     * @param recheckInterval 확인한 뒤에도 끝나지 않은 Saga를 다시 확인할 때까지의 시간
     * @param batchSize       한 주기에 확인하는 최대 건수
     */
    public record Deadline(
            @DefaultValue("true") boolean enabled,
            @DefaultValue("30s") Duration pollInterval,
            @DefaultValue("1m") Duration recheckInterval,
            @DefaultValue("50") int batchSize
    ) {
    }
}
