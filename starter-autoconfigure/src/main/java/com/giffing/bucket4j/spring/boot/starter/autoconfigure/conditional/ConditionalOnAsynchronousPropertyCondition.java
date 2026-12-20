package com.giffing.bucket4j.spring.boot.starter.autoconfigure.conditional;

import org.springframework.context.annotation.Conditional;

import java.lang.annotation.*;

/**
 * {@link Conditional @Conditional} that only matches when in the Bucket4j properties
 * asynchronous configuration exists, such as a reactive filter or method-based AOP with the async starter.
 */
@Target({ElementType.TYPE, ElementType.METHOD})
@Retention(RetentionPolicy.RUNTIME)
@Documented
@Conditional(OnAsynchronousPropertyCondition.class)
public @interface ConditionalOnAsynchronousPropertyCondition {
}
