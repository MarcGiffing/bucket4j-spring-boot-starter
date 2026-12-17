package com.giffing.bucket4j.spring.boot.starter.context.constraintvalidations;

import com.giffing.bucket4j.spring.boot.starter.context.properties.BandWidth;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

import java.time.Duration;
import java.time.temporal.ChronoUnit;

public class BandWidthRefillValidator implements ConstraintValidator<ValidBandWidthRefill, BandWidth> {

    @Override
    public boolean isValid(BandWidth bandwidth, ConstraintValidatorContext context) {
        if (bandwidth == null || bandwidth.getUnit() == null || bandwidth.getTime() <= 0
                || (bandwidth.getUnit() != ChronoUnit.DAYS && bandwidth.getUnit().isDurationEstimated())) {
            return true;
        }

        long periodNanos;
        try {
            periodNanos = Duration.of(bandwidth.getTime(), bandwidth.getUnit()).toNanos();
        } catch (ArithmeticException exception) {
            context.disableDefaultConstraintViolation();
            context.buildConstraintViolationWithTemplate("Refill period must not exceed Long.MAX_VALUE nanoseconds")
                    .addPropertyNode("time").addConstraintViolation();
            return false;
        }

        if (bandwidth.getCapacity() <= 0
                || (bandwidth.getRefillCapacity() != null && bandwidth.getRefillCapacity() <= 0)) {
            return true;
        }

        boolean usesDefaultRefill = bandwidth.getRefillCapacity() == null;
        long refillTokens = usesDefaultRefill ? bandwidth.getCapacity() : bandwidth.getRefillCapacity();
        if (refillTokens > periodNanos) {
            context.disableDefaultConstraintViolation();
            context.buildConstraintViolationWithTemplate("Refill rate must not exceed one token per nanosecond")
                    .addPropertyNode(usesDefaultRefill ? "capacity" : "refillCapacity").addConstraintViolation();
            return false;
        }
        return true;
    }
}
