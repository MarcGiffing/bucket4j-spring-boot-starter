package com.giffing.bucket4j.spring.boot.starter.core.exception;

import lombok.Getter;

import java.io.Serial;

@Getter
public class ExecutePredicateInstantiationException extends Bucket4jGeneralException {

    @Serial
    private static final long serialVersionUID = 1L;

    private final String executePredicateName;

    private final Class<?> instantiationException;

    public ExecutePredicateInstantiationException(String executePredicateName, Class<?> instantiationException) {
        this(executePredicateName, instantiationException, null);
    }

    public ExecutePredicateInstantiationException(String executePredicateName, Class<?> instantiationException, Throwable cause) {
        super(instantiationException == null
                ? "Unknown execute predicate '%s'".formatted(executePredicateName)
                : "Can't create a new instance for predicate '%s' and class %s"
                        .formatted(executePredicateName, instantiationException.getName()), cause);
        this.executePredicateName = executePredicateName;
        this.instantiationException = instantiationException;
    }

}
