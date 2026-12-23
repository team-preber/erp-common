package com.preber.erpcommon.redis.support;

import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.StandardEnvironment;

/**
 * 테스트를 실행한 셸이나 CI의 REDIS_* 환경변수가 연결 설정에 섞이지 않게 한다. 필요한 값은 테스트가 직접 지정한다.
 */
public class IsolatedEnvironmentInitializer implements ApplicationContextInitializer<ConfigurableApplicationContext> {

    @Override
    public void initialize(ConfigurableApplicationContext context) {
        context.getEnvironment().getPropertySources()
                .remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
    }
}
