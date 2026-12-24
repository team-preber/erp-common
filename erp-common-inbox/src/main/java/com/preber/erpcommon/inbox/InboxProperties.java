package com.preber.erpcommon.inbox;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Inbox 설정.
 *
 * @param retention 처리 기록 보관 기간. Kafka 보관 기간과 DLT 재처리 기간보다 짧으면 중복을 막지 못한다
 */
@ConfigurationProperties("erp.inbox")
public record InboxProperties(@DefaultValue("30d") Duration retention, @DefaultValue Cleanup cleanup) {

    /**
     * @param enabled 보관 기간이 지난 기록을 지울지 여부
     */
    public record Cleanup(@DefaultValue("true") boolean enabled) {
    }
}
