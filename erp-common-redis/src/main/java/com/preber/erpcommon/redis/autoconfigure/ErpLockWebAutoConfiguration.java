package com.preber.erpcommon.redis.autoconfigure;

import com.preber.erpcommon.redis.lock.LockExceptionHandler;
import com.preber.erpcommon.web.response.ErpResponse;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Import;

/**
 * 분산 락을 쓰는 웹 서비스에 락 예외 처리기를 등록한다.
 * erp-common-web이 없는 서비스에서도 분산 락을 쓸 수 있도록 ErpLockAutoConfiguration과 분리한다.
 */
@AutoConfiguration
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@ConditionalOnClass(ErpResponse.class)
@ConditionalOnProperty(prefix = "erp.redis.lock", name = "enabled", havingValue = "true")
@Import(LockExceptionHandler.class)
public class ErpLockWebAutoConfiguration {
}
