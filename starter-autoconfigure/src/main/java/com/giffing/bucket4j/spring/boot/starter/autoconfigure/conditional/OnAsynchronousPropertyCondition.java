package com.giffing.bucket4j.spring.boot.starter.autoconfigure.conditional;

import com.giffing.bucket4j.spring.boot.starter.context.FilterMethod;
import com.giffing.bucket4j.spring.boot.starter.context.properties.Bucket4JBootProperties;
import org.springframework.boot.autoconfigure.condition.ConditionOutcome;
import org.springframework.boot.autoconfigure.condition.SpringBootCondition;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.context.annotation.ConditionContext;
import org.springframework.core.type.AnnotatedTypeMetadata;
import org.springframework.util.ClassUtils;

import java.util.List;

public class OnAsynchronousPropertyCondition extends SpringBootCondition {

    private static final String ASYNC_AOP_ASPECT_CLASS =
            "com.giffing.bucket4j.spring.boot.starter.async.aop.aspect.AsyncRateLimitAspect";

    @Override
    public ConditionOutcome getMatchOutcome(ConditionContext context, AnnotatedTypeMetadata metadata) {
        var bucket4jProperties = Binder.get(context.getEnvironment()).bind("bucket4j", Bucket4JBootProperties.class).orElse(null);
        if (bucket4jProperties == null) {
            return ConditionOutcome.noMatch("@ConditionalOnAsynchronousPropertyCondition Bucket4jBootProperties not configured");
        }
        var reactiveFilterConfigurationExists = bucket4jProperties.getFilters()
                .stream()
                .anyMatch(x -> List.of(FilterMethod.WEBFLUX).contains(x.getFilterMethod()));
        var asyncMethodAopConfigurationExists = !bucket4jProperties.getMethods().isEmpty()
                && ClassUtils.isPresent(ASYNC_AOP_ASPECT_CLASS, context.getClassLoader());
        if (reactiveFilterConfigurationExists || asyncMethodAopConfigurationExists) {
            return ConditionOutcome.match("@ConditionalOnAsynchronousPropertyCondition Found reactive filter or asynchronous method AOP");
        } else {
            return ConditionOutcome.noMatch("@ConditionalOnAsynchronousPropertyCondition No reactive filter or asynchronous method AOP configured");
        }
    }
}
