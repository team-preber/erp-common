package com.preber.erpcommon.web.autoconfigure;

import com.preber.erpcommon.web.exception.GlobalExceptionHandler;
import com.preber.erpcommon.web.response.ErpResponseAdvice;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Import;

@AutoConfiguration
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@Import({GlobalExceptionHandler.class, ErpResponseAdvice.class})
public class ErpCommonWebAutoConfiguration {
}
