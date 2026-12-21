package com.giffing.bucket4j.spring.boot.starter.context.properties;

import com.giffing.bucket4j.spring.boot.starter.context.CacheErrorStrategy;
import com.giffing.bucket4j.spring.boot.starter.context.RateLimiting;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import lombok.ToString;

@Data
@ToString
public class MethodProperties {

    /**
     * The name of the configuration to reference in the {@link RateLimiting} annotation.
     */
    @NotBlank
    private String name;

    /**
     * The name of the cache.
     */
    @NotBlank
    private String cacheName;

    /**
     * Evaluates the limit without rejecting method calls.
     */
    private boolean dryRun;

    /**
     * The rate limit configuration
     */
    @NotNull
    @Valid
    private RateLimit rateLimit;

    /**
     * Overrides the global ProxyManager options ({@code bucket4j.proxy}) for this method configuration.
     */
    @Valid
    private ProxyManagerProperties proxy;

    /**
     * Overrides the global cache error behaviour ({@code bucket4j.on-cache-error}) for this method configuration.
     */
    private CacheErrorStrategy onCacheError;

}