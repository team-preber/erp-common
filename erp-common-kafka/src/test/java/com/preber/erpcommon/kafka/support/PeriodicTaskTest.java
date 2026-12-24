package com.preber.erpcommon.kafka.support;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class PeriodicTaskTest {

    private PeriodicTask task;

    @AfterEach
    void tearDown() {
        if (task != null) {
            task.stop();
        }
    }

    @Test
    @DisplayName("한 번 실패해도 다음 주기에 다시 실행한다")
    void keepsRunningAfterTaskFailure() throws InterruptedException {
        CountDownLatch runs = new CountDownLatch(2);
        task = new PeriodicTask("test-task", Duration.ofMillis(20), () -> {
            runs.countDown();
            throw new IllegalStateException("실패");
        });

        task.start();

        assertThat(runs.await(5, TimeUnit.SECONDS)).isTrue();
        assertThat(task.isRunning()).isTrue();
    }

    @Test
    @DisplayName("멈출 때 실행 중인 작업이 끝나기를 기다리고 이후에는 실행하지 않는다")
    void stopWaitsForRunningTask() throws InterruptedException {
        CountDownLatch started = new CountDownLatch(1);
        AtomicBoolean finished = new AtomicBoolean();
        AtomicInteger runs = new AtomicInteger();
        task = new PeriodicTask("test-task", Duration.ofMillis(20), () -> {
            runs.incrementAndGet();
            started.countDown();
            try {
                Thread.sleep(300);
                finished.set(true);
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
            }
        });
        task.start();
        assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();

        task.stop();

        assertThat(finished).isTrue();
        assertThat(task.isRunning()).isFalse();
        int runsAtStop = runs.get();
        Thread.sleep(100);
        assertThat(runs).hasValue(runsAtStop);
    }

    @Test
    @DisplayName("계속 도는 작업도 종료 신호를 받으면 바로 멈춘다")
    void signalsRunningTaskToStop() throws InterruptedException {
        CountDownLatch started = new CountDownLatch(1);
        AtomicBoolean signaled = new AtomicBoolean();
        task = new PeriodicTask("test-task", Duration.ofMillis(20), stopping -> {
            started.countDown();
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
            while (!stopping.getAsBoolean() && System.nanoTime() < deadline) {
                Thread.onSpinWait();
            }
            signaled.set(stopping.getAsBoolean());
        });
        task.start();
        assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();

        task.stop();

        assertThat(signaled).isTrue();
    }
}
