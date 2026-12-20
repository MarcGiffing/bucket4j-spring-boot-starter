package com.giffing.bucket4j.spring.boot.starter.autoconfigure.conditional;

import org.springframework.context.annotation.Condition;
import org.springframework.context.annotation.ConditionContext;
import org.springframework.core.Ordered;
import org.springframework.core.type.AnnotatedTypeMetadata;

public class RejectLegacyBucket4jPropertiesCondition implements Condition, Ordered {

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE;
    }

    @Override
    public boolean matches(ConditionContext context, AnnotatedTypeMetadata metadata) {
        var environment = context.getEnvironment();
        var legacyProperties = new String[][] {
                {"bucket4j.cache-to-use", "bucket4j.cache-provider"},
                {"bucket4j.filter-config-caching-enabled", "bucket4j.filter-configuration-cache.enabled"},
                {"bucket4j.filter-config-cache-name", "bucket4j.filter-configuration-cache.name"}
        };
        for (var legacyProperty : legacyProperties) {
            if (environment.containsProperty(legacyProperty[0])) {
                throw new IllegalStateException("Property '" + legacyProperty[0]
                        + "' is no longer supported; use '" + legacyProperty[1] + "' instead.");
            }
        }
        return true;
    }
}
