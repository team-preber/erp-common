package com.preber.erpcommon.redis.autoconfigure;

import com.preber.erpcommon.redis.lock.LockAcquisitionException;
import com.preber.erpcommon.redis.lock.LockExceptionHandler;
import com.preber.erpcommon.redis.lock.LockTimeoutException;
import com.preber.erpcommon.web.autoconfigure.ErpCommonWebAutoConfiguration;
import com.preber.erpcommon.web.response.ErpResponse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.context.annotation.ImportCandidates;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import static org.assertj.core.api.Assertions.assertThat;

@ExtendWith(OutputCaptureExtension.class)
class ErpLockWebAutoConfigurationTest {

    private static final String LOCK_ENABLED = "erp.redis.lock.enabled=true";
    private static final String KEY = "erp-inventory:lock:warehouse:1";

    private final WebApplicationContextRunner webRunner = new WebApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(
                    ErpCommonWebAutoConfiguration.class, ErpLockWebAutoConfiguration.class));

    @Test
    @DisplayName("대기 시간 초과는 409 LOCK_CONFLICT로 응답하고 요청 정보와 락 키는 로그에만 남긴다")
    void respondsConflictOnTimeout(CapturedOutput output) {
        assertLockFailure("/timeout", HttpStatus.CONFLICT, "LOCK_CONFLICT");
        assertThat(output).contains("WARN", "GET /timeout", KEY);
    }

    @Test
    @DisplayName("Redis 오류는 503 LOCK_UNAVAILABLE로 응답하고 원인 예외를 로그에 남긴다")
    void respondsUnavailableOnRedisFailure(CapturedOutput output) {
        assertLockFailure("/redis-failure", HttpStatus.SERVICE_UNAVAILABLE, "LOCK_UNAVAILABLE");
        assertThat(output).contains("ERROR", "GET /redis-failure", KEY, "연결 실패");
    }

    @Test
    @DisplayName("락을 켠 웹 서비스에서만 처리기를 등록한다")
    void registersOnlyForWebServiceWithLock() {
        webRunner.withPropertyValues(LOCK_ENABLED)
                .run(context -> assertThat(context).hasSingleBean(LockExceptionHandler.class));
        webRunner.run(context -> assertThat(context).doesNotHaveBean(LockExceptionHandler.class));
        new ApplicationContextRunner().withPropertyValues(LOCK_ENABLED)
                .withConfiguration(AutoConfigurations.of(ErpLockWebAutoConfiguration.class))
                .run(context -> assertThat(context).doesNotHaveBean(LockExceptionHandler.class));
    }

    @Test
    @DisplayName("erp-common-web이 없어도 기동한다")
    void startsWithoutCommonWeb() {
        new WebApplicationContextRunner().withPropertyValues(LOCK_ENABLED)
                .withClassLoader(new FilteredClassLoader("com.preber.erpcommon.web"))
                .withConfiguration(AutoConfigurations.of(ErpLockWebAutoConfiguration.class))
                .run(context -> assertThat(context).hasNotFailed().doesNotHaveBean("lockExceptionHandler")
                        .doesNotHaveBean(LockExceptionHandler.class));
    }

    @Test
    @DisplayName("자동 설정 목록에 등록되어 있다")
    void isListedAsAutoConfiguration() {
        assertThat(ImportCandidates.load(AutoConfiguration.class, getClass().getClassLoader()))
                .contains(ErpLockWebAutoConfiguration.class.getName());
    }

    private void assertLockFailure(String uri, HttpStatus status, String code) {
        webRunner.withPropertyValues(LOCK_ENABLED).withUserConfiguration(TestWebConfig.class).run(context -> {
            MvcTestResult result = MockMvcTester.from(context).get().uri(uri).exchange();

            assertThat(result).hasStatus(status);
            assertThat(result).bodyJson().extractingPath("$.code").isEqualTo(code);
            assertThat(result).bodyText().doesNotContain(KEY);
        });
    }

    @Configuration(proxyBeanMethods = false)
    @EnableWebMvc
    @Import(LockFailureController.class)
    static class TestWebConfig {
    }

    @RestController
    static class LockFailureController {

        @GetMapping("/timeout")
        ErpResponse<Void> timeout() {
            throw new LockTimeoutException(KEY);
        }

        @GetMapping("/redis-failure")
        ErpResponse<Void> redisFailure() {
            throw new LockAcquisitionException(KEY, new IllegalStateException("연결 실패"));
        }
    }
}
