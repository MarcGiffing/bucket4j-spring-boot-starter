package com.giffing.bucket4j.spring.boot.starter.context.constraintvalidations;

import com.giffing.bucket4j.spring.boot.starter.context.RefillSpeed;
import com.giffing.bucket4j.spring.boot.starter.context.properties.BandWidth;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

import java.time.Duration;
import java.time.temporal.ChronoUnit;

public class BandWidthRefillValidator implements ConstraintValidator<ValidBandWidthRefill, BandWidth> {

    @Override
    public boolean isValid(BandWidth bandwidth, ConstraintValidatorContext context) {
        if (bandwidth == null) {
            return true;
        }
        boolean alignmentValid = isAlignmentValid(bandwidth, context);
        return isRefillRateValid(bandwidth, context) && alignmentValid;
    }

    private boolean isAlignmentValid(BandWidth bandwidth, ConstraintValidatorContext context) {
        boolean valid = true;
        if (bandwidth.getRefillSpeed() != RefillSpeed.INTERVAL_ALIGNED) {
            valid &= rejectIf(bandwidth.getTimeOfFirstRefill() != null, "timeOfFirstRefill",
                    "timeOfFirstRefill requires refill-speed interval_aligned", context);
            valid &= rejectIf(bandwidth.getZone() != null, "zone",
                    "zone requires refill-speed interval_aligned", context);
            valid &= rejectIf(bandwidth.isAdaptiveInitialTokens(), "adaptiveInitialTokens",
                    "adaptiveInitialTokens requires refill-speed interval_aligned", context);
        } else {
            valid &= rejectIf(bandwidth.isAdaptiveInitialTokens() && bandwidth.getInitialCapacity() != null, "initialCapacity",
                    "initialCapacity can't be combined with adaptiveInitialTokens", context);
        }
        return valid;
    }

    private static boolean rejectIf(boolean invalid, String property, String message, ConstraintValidatorContext context) {
        if (invalid) {
            context.disableDefaultConstraintViolation();
            context.buildConstraintViolationWithTemplate(message)
                    .addPropertyNode(property).addConstraintViolation();
        }
        return !invalid;
    }

    private boolean isRefillRateValid(BandWidth bandwidth, ConstraintValidatorContext context) {
        if (bandwidth.getUnit() == null || bandwidth.getTime() <= 0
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
