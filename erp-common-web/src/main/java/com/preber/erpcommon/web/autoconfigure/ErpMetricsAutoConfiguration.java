package com.preber.erpcommon.web.autoconfigure;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigureOrder;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.PropertySource;
import org.springframework.core.Ordered;

/**
 * Actuator를 쓰는 서비스가 JVM 등의 지표를 /actuator/prometheus로 내보내도록 기본값을 제공한다.
 * 우선순위가 가장 낮은 기본값이므로 서비스의 application.yaml에 같은 설정이 있으면 그 값을 쓴다.
 * Actuator는 엔드포인트를 등록할 때 공개 설정을 읽으므로 다른 자동 설정보다 먼저 적용한다.
 */
@AutoConfiguration
@AutoConfigureOrder(Ordered.HIGHEST_PRECEDENCE)
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@PropertySource("classpath:erp-metrics-defaults.properties")
public class ErpMetricsAutoConfiguration {
}
