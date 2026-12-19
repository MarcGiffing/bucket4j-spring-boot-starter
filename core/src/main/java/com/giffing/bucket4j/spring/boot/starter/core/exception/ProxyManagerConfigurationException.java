package com.giffing.bucket4j.spring.boot.starter.core.exception;

import lombok.Getter;

import java.io.Serial;

/**
 * Thrown if the configured ProxyManager options ({@code bucket4j.proxy}) are invalid
 * or not supported by the used cache implementation.
 */
@Getter
public class ProxyManagerConfigurationException extends Bucket4jGeneralException {

    @Serial
    private static final long serialVersionUID = 1L;

    private final String cacheName;

    public ProxyManagerConfigurationException(String cacheName, String message) {
        this(cacheName, message, null);
    }

    public ProxyManagerConfigurationException(String cacheName, String message, Throwable cause) {
        super(message, cause);
        this.cacheName = cacheName;
    }

}
