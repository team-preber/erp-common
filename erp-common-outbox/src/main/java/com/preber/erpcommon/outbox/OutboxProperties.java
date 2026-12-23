package com.preber.erpcommon.outbox;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.util.Assert;

/**
 * Outbox 발행 설정.
 *
 * @param pollInterval   대기 메시지 조회 주기
 * @param batchSize      한 번에 선점하는 건수
 * @param maxAttempts    최대 발행 시도 횟수. 다 쓰면 FAILED가 된다
 * @param initialBackoff 첫 재시도 간격. 실패할 때마다 두 배로 늘린다
 * @param maxBackoff     최대 재시도 간격
 * @param sendTimeout    한 배치를 모두 보낸 뒤 브로커 응답을 기다리는 시간. 프로듀서의 delivery.timeout.ms보다 길어야 한다
 * @param lease          선점 유지 시간. 지나면 다른 인스턴스가 다시 발행한다
 * @param retention      발행 완료 메시지 보관 기간
 */
@ConfigurationProperties("erp.outbox")
public record OutboxProperties(
        @DefaultValue Relay relay,
        @DefaultValue("1s") Duration pollInterval,
        @DefaultValue("100") int batchSize,
        @DefaultValue("10") int maxAttempts,
        @DefaultValue("5s") Duration initialBackoff,
        @DefaultValue("5m") Duration maxBackoff,
        @DefaultValue("30s") Duration sendTimeout,
        @DefaultValue("60s") Duration lease,
        @DefaultValue("7d") Duration retention
) {

    // 한 배치에서 새 전송을 시작할 수 있는 시간
    private static final Duration SEND_WINDOW = Duration.ofSeconds(5);

    // send 호출이 막힐 수 있는 시간(erp-kafka-defaults.properties의 max.block.ms)
    private static final Duration SEND_BLOCK = Duration.ofSeconds(10);

    public OutboxProperties {
        Assert.isTrue(batchSize >= 1, "erp.outbox.batch-size는 1 이상이어야 합니다.");
        Assert.isTrue(maxAttempts >= 1, "erp.outbox.max-attempts는 1 이상이어야 합니다.");
        Assert.isTrue(lease.compareTo(sendTimeout.plus(SEND_WINDOW).plus(SEND_BLOCK)) > 0,
                "erp.outbox.lease는 send-timeout보다 15초 넘게 길어야 합니다.");
    }

    Duration sendWindow() {
        return sendTimeout.compareTo(SEND_WINDOW) < 0 ? sendTimeout : SEND_WINDOW;
    }

    /**
     * @param enabled 이 인스턴스에서 발행할지 여부. 꺼도 저장은 된다
     */
    public record Relay(@DefaultValue("true") boolean enabled) {
    }
}
