package com.example.airepo.chat;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.security.concurrent.DelegatingSecurityContextRunnable;
import org.springframework.security.core.context.SecurityContextHolder;

@Configuration(proxyBeanMethods = false)
class ChatStreamExecutor {

    @Bean
    ThreadPoolTaskExecutor chatStreamPool() {
        var executor = new ThreadPoolTaskExecutor();
        executor.setThreadNamePrefix("askrepo-stream-");
        executor.setCorePoolSize(4);
        executor.setMaxPoolSize(4);
        executor.setQueueCapacity(16);
        executor.setTaskDecorator(task -> {
            var context = SecurityContextHolder.createEmptyContext();
            context.setAuthentication(SecurityContextHolder.getContext().getAuthentication());
            return new DelegatingSecurityContextRunnable(task, context);
        });
        return executor;
    }
}
