package com.giffing.bucket4j.spring.boot.starter.context.constraintvalidations;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * The max wait time must be positive and can't be combined with a post execute condition.
 */
@Constraint(validatedBy = RateLimitMaxWaitTimeValidator.class)
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.TYPE})
public @interface ValidMaxWaitTime {
    String message() default "Invalid max wait time";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
