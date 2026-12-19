package com.giffing.bucket4j.spring.boot.starter.context.constraintvalidations;

import com.giffing.bucket4j.spring.boot.starter.context.properties.RateLimit;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

public class RateLimitMaxWaitTimeValidator implements ConstraintValidator<ValidMaxWaitTime, RateLimit> {

    @Override
    public boolean isValid(RateLimit rateLimit, ConstraintValidatorContext context) {
        if (rateLimit == null || rateLimit.getMaxWaitTime() == null) {
            return true;
        }
        String message = null;
        if (rateLimit.getMaxWaitTime().isZero() || rateLimit.getMaxWaitTime().isNegative()) {
            message = "maxWaitTime must be positive";
        } else if (rateLimit.getPostExecuteCondition() != null) {
            message = "maxWaitTime can't be combined with postExecuteCondition";
        }
        if (message == null) {
            return true;
        }
        context.disableDefaultConstraintViolation();
        context.buildConstraintViolationWithTemplate(message)
                .addPropertyNode("maxWaitTime").addConstraintViolation();
        return false;
    }
}
