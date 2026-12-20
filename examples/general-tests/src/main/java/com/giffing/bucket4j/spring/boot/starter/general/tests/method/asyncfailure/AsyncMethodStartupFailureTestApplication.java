package com.giffing.bucket4j.spring.boot.starter.general.tests.method.asyncfailure;

import com.giffing.bucket4j.spring.boot.starter.autoconfigure.Bucket4jStartupCheckConfiguration;
import com.giffing.bucket4j.spring.boot.starter.core.cache.AsyncCacheResolver;
import com.giffing.bucket4j.spring.boot.starter.core.cache.SyncCacheResolver;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.EnableAspectJAutoProxy;
import org.springframework.context.annotation.Import;

@SpringBootApplication(excludeName = {
        "com.giffing.bucket4j.spring.boot.starter.aop.config.Bucket4jAopConfig",
        "com.giffing.bucket4j.spring.boot.starter.async.aop.config.Bucket4jAsyncAopConfig"
})
@EnableAspectJAutoProxy
@Import(Bucket4jStartupCheckConfiguration.class)
public class AsyncMethodStartupFailureTestApplication {

    @Bean
    SyncCacheResolver startupCheckSyncCacheResolver() {
        return cacheName -> null;
    }

    @Bean
    @ConditionalOnProperty(name = "test.async-method", havingValue = "true", matchIfMissing = true)
    AsyncMethodStartupFailureContract asyncMethodStartupFailureService() {
        return new AsyncMethodStartupFailureService();
    }

    @Bean
    @ConditionalOnProperty(name = "test.synchronous-method", havingValue = "true")
    SyncMethodStartupFailureService syncMethodStartupFailureService() {
        return new SyncMethodStartupFailureService();
    }

    @Bean
    @ConditionalOnProperty(name = "test.async-cache-resolver", havingValue = "true")
    AsyncCacheResolver startupCheckAsyncCacheResolver() {
        return cacheName -> null;
    }
}
