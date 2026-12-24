package com.preber.erpcommon.saga;

import static com.preber.erpcommon.saga.SagaStatus.COMPENSATED;
import static com.preber.erpcommon.saga.SagaStatus.COMPENSATING;
import static com.preber.erpcommon.saga.SagaStatus.COMPLETED;
import static com.preber.erpcommon.saga.SagaStatus.FAILED;
import static com.preber.erpcommon.saga.SagaStatus.RUNNING;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class SagaStatusTest {

    private static final Map<SagaStatus, Set<SagaStatus>> ALLOWED = Map.of(
            RUNNING, Set.of(RUNNING, COMPLETED, COMPENSATING, FAILED),
            COMPENSATING, Set.of(COMPENSATING, COMPENSATED, FAILED),
            COMPLETED, Set.of(),
            COMPENSATED, Set.of(),
            FAILED, Set.of());

    @Test
    @DisplayName("정해진 전이만 허용한다")
    void allowsOnlyDefinedTransitions() {
        for (SagaStatus from : SagaStatus.values()) {
            for (SagaStatus to : SagaStatus.values()) {
                assertThat(from.canChangeTo(to)).as("%s → %s", from, to).isEqualTo(ALLOWED.get(from).contains(to));
            }
        }
    }

    @Test
    @DisplayName("진행 중과 보상 중만 활성 상태다")
    void activeStatuses() {
        assertThat(SagaStatus.values()).filteredOn(SagaStatus::isActive).containsExactly(RUNNING, COMPENSATING);
    }
}
