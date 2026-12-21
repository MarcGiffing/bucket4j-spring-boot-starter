package com.giffing.bucket4j.spring.boot.starter.autoconfigure.service;

import com.giffing.bucket4j.spring.boot.starter.core.service.ExpressionService;
import com.giffing.bucket4j.spring.boot.starter.core.service.RateLimitService;
import com.giffing.bucket4j.spring.boot.starter.context.properties.Bucket4JBootProperties;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;
import org.springframework.expression.ExpressionParser;
import org.springframework.expression.spel.SpelCompilerMode;
import org.springframework.expression.spel.SpelParserConfiguration;
import org.springframework.expression.spel.standard.SpelExpressionParser;
import org.springframework.scheduling.concurrent.CustomizableThreadFactory;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;

/**
 * General Service configuration which can be imported from other autoconfiguration classes.
 */
@Configuration
public class ServiceConfiguration {

    public static final String BUCKET4J_SCHEDULER = "bucket4jScheduler";


    @Bean
    public ExpressionParser expressionParser() {
        SpelParserConfiguration config = new SpelParserConfiguration(
                SpelCompilerMode.IMMEDIATE,
                this.getClass().getClassLoader());
        return new SpelExpressionParser(config);
    }

    @Bean
    ExpressionService expressionService(ExpressionParser expressionParser, ConfigurableBeanFactory beanFactory) {
        return new ExpressionService(expressionParser, beanFactory);
    }

    @Bean
    RateLimitService rateLimitService(ExpressionService expressionService, Bucket4JBootProperties properties,
                                      @Qualifier(BUCKET4J_SCHEDULER) ObjectProvider<ScheduledExecutorService> scheduler) {
        var rateLimitService = new RateLimitService(expressionService);
        rateLimitService.setNamedPolicies(properties.getPolicies());
        rateLimitService.setMaxWaitScheduler(scheduler::getObject);
        return rateLimitService;
    }

    /**
     * Scheduler to wait non-blocking for tokens if a max-wait-time is configured. It's lazy and only created
     * if an asynchronous rate limit with max-wait-time is executed. Can be replaced by a bean with the same name.
     */
    @Bean(name = BUCKET4J_SCHEDULER, destroyMethod = "shutdown")
    @Lazy
    @ConditionalOnMissingBean(name = BUCKET4J_SCHEDULER)
    ScheduledExecutorService bucket4jScheduler() {
        var threadFactory = new CustomizableThreadFactory("bucket4j-scheduler-");
        threadFactory.setDaemon(true);
        return Executors.newSingleThreadScheduledExecutor(threadFactory);
    }
}
