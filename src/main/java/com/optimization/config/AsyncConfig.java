package com.optimization.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.aop.interceptor.AsyncUncaughtExceptionHandler;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.AsyncConfigurer;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.lang.reflect.Method;
import java.util.concurrent.Executor;

/**
 * Async thread pool configuration for Elasticsearch background indexing.
 *
 * FIX 1 — Implement AsyncConfigurer instead of just @Bean.
 *   AsyncConfigurer lets us register a global AsyncUncaughtExceptionHandler.
 *   Without this, exceptions thrown from @Async methods that return void
 *   are SILENTLY SWALLOWED by Spring — you'll never see them in logs.
 *   With this, they surface properly.
 *
 * FIX 2 — Explicit executor name "taskExecutor" matches the @Async("taskExecutor")
 *   annotation in ElasticSyncServiceImpl. Without the name, Spring uses the default
 *   SimpleAsyncTaskExecutor which creates a new thread per call — catastrophic under load.
 *
 * Thread pool sizing rationale:
 *   - corePoolSize=5: 5 persistent threads ready to handle ES index requests
 *   - maxPoolSize=20: Can burst to 20 under high concurrent order creation
 *   - queueCapacity=500: Buffer for bursts; prevents task rejection up to 500 pending
 *   - keepAlive=60s: Idle threads above core pool size are terminated after 60s
 *
 * For high-throughput systems (10k+ orders/sec), increase core/max pool and queue.
 */
@Configuration
@Slf4j
public class AsyncConfig implements AsyncConfigurer {

    @Bean(name = "taskExecutor")
    public Executor taskExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(5);
        executor.setMaxPoolSize(20);
        executor.setQueueCapacity(500);
        executor.setKeepAliveSeconds(60);
        executor.setThreadNamePrefix("ES-Async-");

        // Caller runs policy: if queue is full and max threads reached,
        // the calling thread executes the task (graceful degradation — sync fallback)
        executor.setRejectedExecutionHandler(
                new java.util.concurrent.ThreadPoolExecutor.CallerRunsPolicy()
        );

        executor.initialize();
        log.info("ES async thread pool initialized: core={}, max={}, queue={}",
                executor.getCorePoolSize(), executor.getMaxPoolSize(), executor.getQueueCapacity());
        return executor;
    }

    /**
     * FIX: Handles exceptions thrown from @Async void methods.
     * Without this, exceptions are silently lost. This logs them so you
     * can see exactly which LR numbers failed to index asynchronously.
     */
    @Override
    public AsyncUncaughtExceptionHandler getAsyncUncaughtExceptionHandler() {
        return new AsyncUncaughtExceptionHandler() {
            @Override
            public void handleUncaughtException(Throwable ex, Method method, Object... params) {
                log.error("Uncaught async exception in method '{}': {}",
                        method.getName(), ex.getMessage(), ex);
            }
        };
    }
}
