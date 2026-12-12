package com.teachingagent.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.Executor;

@Configuration
@EnableAsync
public class AsyncConfig {

    @Bean(name = "parseJobTaskExecutor")
    public Executor parseJobTaskExecutor(
            @Value("${app.async.parse.core-pool-size:1}") int corePoolSize,
            @Value("${app.async.parse.max-pool-size:2}") int maxPoolSize,
            @Value("${app.async.parse.queue-capacity:50}") int queueCapacity,
            @Value("${app.async.keep-alive-seconds:30}") int keepAliveSeconds) {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setThreadNamePrefix("parse-job-");
        executor.setCorePoolSize(Math.max(1, corePoolSize));
        executor.setMaxPoolSize(Math.max(Math.max(1, corePoolSize), maxPoolSize));
        executor.setQueueCapacity(Math.max(1, queueCapacity));
        executor.setKeepAliveSeconds(Math.max(1, keepAliveSeconds));
        executor.setAllowCoreThreadTimeOut(true);
        executor.initialize();
        return executor;
    }

    @Bean(name = "generationJobTaskExecutor")
    public Executor generationJobTaskExecutor(
            @Value("${app.async.generation.core-pool-size:1}") int corePoolSize,
            @Value("${app.async.generation.max-pool-size:2}") int maxPoolSize,
            @Value("${app.async.generation.queue-capacity:50}") int queueCapacity,
            @Value("${app.async.keep-alive-seconds:30}") int keepAliveSeconds) {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setThreadNamePrefix("generation-job-");
        executor.setCorePoolSize(Math.max(1, corePoolSize));
        executor.setMaxPoolSize(Math.max(Math.max(1, corePoolSize), maxPoolSize));
        executor.setQueueCapacity(Math.max(1, queueCapacity));
        executor.setKeepAliveSeconds(Math.max(1, keepAliveSeconds));
        executor.setAllowCoreThreadTimeOut(true);
        executor.initialize();
        return executor;
    }
}
