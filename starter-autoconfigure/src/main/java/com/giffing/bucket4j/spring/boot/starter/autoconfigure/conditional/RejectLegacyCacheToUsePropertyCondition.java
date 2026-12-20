package com.giffing.bucket4j.spring.boot.starter.autoconfigure.conditional;

import org.springframework.context.annotation.Condition;
import org.springframework.context.annotation.ConditionContext;
import org.springframework.core.type.AnnotatedTypeMetadata;

public class RejectLegacyCacheToUsePropertyCondition implements Condition {

    private static final String LEGACY_PROPERTY = "bucket4j.cache-to-use";

    @Override
    public boolean matches(ConditionContext context, AnnotatedTypeMetadata metadata) {
        if (context.getEnvironment().containsProperty(LEGACY_PROPERTY)) {
            throw new IllegalStateException("Property '" + LEGACY_PROPERTY
                    + "' is no longer supported; use 'bucket4j.cache-provider' instead.");
        }
        return true;
    }
}
