package com.example.airepo.chat;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

@Configuration(proxyBeanMethods = false)
class ChatStreamExecutor {

    @Bean
    ThreadPoolTaskExecutor chatStreamPool() {
        var executor = new ThreadPoolTaskExecutor();
        executor.setThreadNamePrefix("askrepo-stream-");
        executor.setCorePoolSize(4);
        executor.setMaxPoolSize(4);
        executor.setQueueCapacity(16);
        return executor;
    }
}
