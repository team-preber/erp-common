package com.preber.erpcommon.kafka.support;

import java.time.Duration;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import org.springframework.context.SmartLifecycle;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

/**
 * 전용 스레드 하나로 작업을 반복한다. 앞 실행이 끝난 뒤 delay만큼 쉬고 다시 실행하며, 실패해도 다음 주기에 이어 간다.
 * 서비스의 @Scheduled 스레드를 막거나 Spring Boot 기본 스케줄러를 바꾸지 않도록 스케줄러를 빈으로 등록하지 않는다.
 */
public final class PeriodicTask implements SmartLifecycle {

    // Outbox 한 배치가 가장 오래 걸리는 시간(전송 5초, 막힌 전송 10초, 응답 대기 30초)
    private static final int STOP_TIMEOUT_SECONDS = 45;

    private final String threadName;
    private final Duration delay;
    private final Consumer<BooleanSupplier> task;

    private ThreadPoolTaskScheduler scheduler;
    private volatile boolean stopping;

    public PeriodicTask(String threadName, Duration delay, Runnable task) {
        this(threadName, delay, stopping -> task.run());
    }

    // 한 번 실행이 길어질 수 있는 작업은 stopping이 true면 하던 단위까지만 끝내고 돌아와야 한다.
    public PeriodicTask(String threadName, Duration delay, Consumer<BooleanSupplier> task) {
        this.threadName = threadName;
        this.delay = delay;
        this.task = task;
    }

    @Override
    public synchronized void start() {
        if (scheduler != null) {
            return;
        }
        stopping = false;
        scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(1);
        scheduler.setThreadNamePrefix(threadName + "-");
        scheduler.setWaitForTasksToCompleteOnShutdown(true);
        scheduler.setAwaitTerminationSeconds(STOP_TIMEOUT_SECONDS);
        scheduler.initialize();
        scheduler.scheduleWithFixedDelay(() -> task.accept(() -> stopping), delay);
    }

    @Override
    public synchronized void stop() {
        if (scheduler == null) {
            return;
        }
        stopping = true;
        scheduler.shutdown();
        scheduler = null;
    }

    @Override
    public synchronized boolean isRunning() {
        return scheduler != null;
    }
}
