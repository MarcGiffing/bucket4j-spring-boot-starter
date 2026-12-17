package com.giffing.bucket4j.spring.boot.starter.context.constraintvalidations;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;

import java.lang.annotation.*;

@Documented
@Constraint(validatedBy = BandWidthRefillValidator.class)
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
public @interface ValidBandWidthRefill {
    String message() default "Invalid bandwidth refill configuration";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
