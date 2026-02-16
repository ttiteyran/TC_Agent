package com.tcagent.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.Executor;

/**
 * Configuration for async processing capabilities
 */
@Slf4j
@Configuration
@EnableAsync
public class AsyncConfig {
    
    /**
     * Task executor for RDP event processing
     */
    @Bean(name = "rdpEventTaskExecutor")
    public Executor rdpEventTaskExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(4);
        executor.setQueueCapacity(100);
        executor.setThreadNamePrefix("rdp-event-");
        executor.setRejectedExecutionHandler(new java.util.concurrent.ThreadPoolExecutor.CallerRunsPolicy());
        executor.initialize();
        
        log.info("Initialized RDP event task executor with core pool size: {}, max pool size: {}", 
                 executor.getCorePoolSize(), executor.getMaxPoolSize());
        
        return executor;
    }
}
