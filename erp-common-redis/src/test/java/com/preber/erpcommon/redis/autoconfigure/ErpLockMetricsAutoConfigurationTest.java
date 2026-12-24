package com.preber.erpcommon.redis.autoconfigure;

import com.preber.erpcommon.redis.lock.DistributedLock;
import com.preber.erpcommon.redis.lock.LockMetrics;
import com.preber.erpcommon.redis.lock.LockTimeoutException;
import com.preber.erpcommon.redis.support.IsolatedEnvironmentInitializer;
import com.preber.erpcommon.testsupport.container.EnableRedisTestContainer;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.prometheusmetrics.PrometheusMeterRegistry;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.redisson.api.RedissonClient;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.aop.AopAutoConfiguration;
import org.springframework.boot.context.annotation.ImportCandidates;
import org.springframework.boot.data.redis.autoconfigure.DataRedisAutoConfiguration;
import org.springframework.boot.micrometer.metrics.autoconfigure.CompositeMeterRegistryAutoConfiguration;
import org.springframework.boot.micrometer.metrics.autoconfigure.MetricsAutoConfiguration;
import org.springframework.boot.micrometer.metrics.autoconfigure.export.prometheus.PrometheusMetricsExportAutoConfiguration;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.testcontainers.lifecycle.TestcontainersLifecycleApplicationContextInitializer;
import org.springframework.boot.testcontainers.service.connection.ServiceConnectionAutoConfiguration;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

class ErpLockMetricsAutoConfigurationTest {

    private static final String LOCK_ENABLED = "erp.redis.lock.enabled=true";
    private static final String METHOD = "method=\"LockedService.run\"";

    // 자동 설정의 적용 순서도 확인하도록 일부러 락 설정을 앞에 둔다.
    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withInitializer(new IsolatedEnvironmentInitializer())
            .withConfiguration(AutoConfigurations.of(
                    ErpLockMetricsAutoConfiguration.class,
                    ErpLockAutoConfiguration.class,
                    ErpRedisConnectionAutoConfiguration.class,
                    DataRedisAutoConfiguration.class,
                    AopAutoConfiguration.class,
                    MetricsAutoConfiguration.class,
                    PrometheusMetricsExportAutoConfiguration.class,
                    CompositeMeterRegistryAutoConfiguration.class));

    @Test
    @DisplayName("실제 Redis에서 대기, 시간 초과, 보유 중인 락을 Prometheus 형식으로 내보낸다")
    void exportsToPrometheus() {
        runner.withInitializer(new TestcontainersLifecycleApplicationContextInitializer())
                .withConfiguration(AutoConfigurations.of(ServiceConnectionAutoConfiguration.class))
                .withUserConfiguration(RedisContainerConfig.class)
                .withPropertyValues(LOCK_ENABLED, "management.metrics.tags.application=erp-test")
                .run(context -> {
                    LockedService service = context.getBean(LockedService.class);
                    PrometheusMeterRegistry registry = context.getBean(PrometheusMeterRegistry.class);
                    CountDownLatch locked = new CountDownLatch(1);
                    CountDownLatch release = new CountDownLatch(1);

                    try (ExecutorService executor = Executors.newSingleThreadExecutor()) {
                        Future<?> holder = executor.submit(() -> service.run(1L, () -> {
                            locked.countDown();
                            await(release);
                        }));
                        try {
                            await(locked);
                            assertThatThrownBy(() -> service.run(1L, () -> { }))
                                    .isInstanceOf(LockTimeoutException.class);

                            assertThat(valueOf(registry, "erp_lock_active_seconds_count", METHOD)).isOne();
                            assertThat(valueOf(registry, "erp_lock_active_seconds_max", METHOD)).isPositive();
                        } finally {
                            release.countDown();
                        }
                        holder.get(10, TimeUnit.SECONDS);
                    }

                    assertThat(valueOf(registry, "erp_lock_active_seconds_count", METHOD)).isZero();
                    assertThat(valueOf(registry, "erp_lock_hold_seconds_count", METHOD)).isOne();
                    assertThat(valueOf(registry, "erp_lock_wait_seconds_count", "outcome=\"acquired\"")).isOne();
                    assertThat(valueOf(registry, "erp_lock_wait_seconds_count", "outcome=\"timeout\"")).isOne();
                    assertThat(valueOf(registry, "erp_lock_wait_seconds_count", "outcome=\"error\"")).isZero();
                    assertThat(registry.scrape())
                            .contains("erp_lock_wait_seconds_bucket", "erp_lock_hold_seconds_bucket")
                            .contains("application=\"erp-test\"")
                            .doesNotContain("erp-test:lock:resource");
                });
    }

    @Test
    @DisplayName("지표 기능이 없거나 락을 켜지 않으면 등록하지 않고 기동한다")
    void backsOffWithoutMetricsOrLock() {
        ApplicationContextRunner lockOnly = new ApplicationContextRunner()
                .withInitializer(new IsolatedEnvironmentInitializer())
                .withBean(RedissonClient.class, () -> mock(RedissonClient.class))
                .withConfiguration(AutoConfigurations.of(
                        ErpLockMetricsAutoConfiguration.class, ErpLockAutoConfiguration.class));

        lockOnly.withPropertyValues(LOCK_ENABLED)
                .run(context -> assertThat(context).hasNotFailed().doesNotHaveBean(LockMetrics.class)
                        .hasBean("distributedLockAspect"));
        lockOnly.withPropertyValues(LOCK_ENABLED).withClassLoader(new FilteredClassLoader("io.micrometer"))
                .run(context -> assertThat(context).hasNotFailed().doesNotHaveBean(LockMetrics.class)
                        .hasBean("distributedLockAspect"));
        runner.run(context -> assertThat(context).hasNotFailed().hasSingleBean(MeterRegistry.class)
                .doesNotHaveBean(LockMetrics.class));
    }

    @Test
    @DisplayName("자동 설정 목록에 등록되어 있다")
    void isListedAsAutoConfiguration() {
        assertThat(ImportCandidates.load(AutoConfiguration.class, getClass().getClassLoader()))
                .contains(ErpLockMetricsAutoConfiguration.class.getName());
    }

    private static double valueOf(PrometheusMeterRegistry registry, String name, String label) {
        return registry.scrape().lines()
                .filter(line -> line.startsWith(name + "{") && line.contains(label))
                .mapToDouble(line -> Double.parseDouble(line.substring(line.lastIndexOf(' ') + 1)))
                .findFirst()
                .orElseThrow(() -> new AssertionError(name + " 없음\n" + registry.scrape()));
    }

    private static void await(CountDownLatch latch) {
        try {
            assertThat(latch.await(10, TimeUnit.SECONDS)).isTrue();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    @Configuration(proxyBeanMethods = false)
    @EnableRedisTestContainer
    @Import(LockedService.class)
    static class RedisContainerConfig {
    }

    static class LockedService {

        @DistributedLock(key = "'erp-test:lock:resource:' + #id", waitTime = 200, timeUnit = TimeUnit.MILLISECONDS)
        public void run(Long id, Runnable action) {
            action.run();
        }
    }
}
