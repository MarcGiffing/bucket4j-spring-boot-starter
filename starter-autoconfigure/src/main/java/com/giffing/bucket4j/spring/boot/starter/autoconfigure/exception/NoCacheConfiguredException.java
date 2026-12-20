package com.giffing.bucket4j.spring.boot.starter.autoconfigure.exception;

import lombok.Getter;

/**
 * This exception should be thrown if no cache configuration was found.
 */
@Getter
public class NoCacheConfiguredException extends com.giffing.bucket4j.spring.boot.starter.core.exception.Bucket4jGeneralException {

    private final String cacheProvider;

    public NoCacheConfiguredException(String cacheProvider) {
        this.cacheProvider = cacheProvider;
    }
}
