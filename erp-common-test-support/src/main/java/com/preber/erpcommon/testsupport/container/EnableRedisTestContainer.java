package com.preber.erpcommon.testsupport.container;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.context.annotation.Import;

/** 테스트 클래스에 Redis Testcontainer를 연결한다. */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@Import(RedisContainerConfig.class)
public @interface EnableRedisTestContainer {
}
