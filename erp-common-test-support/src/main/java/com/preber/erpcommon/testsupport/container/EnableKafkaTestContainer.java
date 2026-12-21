package com.preber.erpcommon.testsupport.container;

import org.springframework.context.annotation.Import;

import java.lang.annotation.*;

/**
 * 테스트 클래스에 Kafka Testcontainer를 연결한다.
 * spring.kafka.bootstrap-servers는 @ServiceConnection으로 자동 설정된다.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@Import(KafkaContainerConfig.class)
public @interface EnableKafkaTestContainer {
}
