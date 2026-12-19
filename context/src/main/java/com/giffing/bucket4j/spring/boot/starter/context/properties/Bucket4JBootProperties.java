package com.giffing.bucket4j.spring.boot.starter.context.properties;

import com.giffing.bucket4j.spring.boot.starter.context.CacheErrorStrategy;
import com.giffing.bucket4j.spring.boot.starter.context.RateLimitHeaderStyle;
import com.giffing.bucket4j.spring.boot.starter.context.RateLimiting;
import com.giffing.bucket4j.spring.boot.starter.context.converter.EnumValue;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.http.HttpStatus;
import org.springframework.validation.annotation.Validated;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Holds all the relevant starter properties which can be configured with
 * Spring Boots application.properties / application.yml configuration files.
 */
@Data
@ConfigurationProperties(prefix = Bucket4JBootProperties.PROPERTY_PREFIX)
@Validated
public class Bucket4JBootProperties {

    public static final String PROPERTY_PREFIX = "bucket4j";

    /**
     * Enables or disables the Bucket4j Spring Boot Starter.
     */
    @NotNull
    private Boolean enabled = true;

    /**
     * Sets the cache implementation which should be auto configured.
     * This property can be used if multiple caches are configured by the starter
     * and you have to choose one due to a startup error.
     * <ul>
     * 	<li>jcache</li>
     *  <li>hazelcast</li>
     *  <li>ignite</li>
     *  <li>redis</li>
     * </ul>
     */
    private String cacheToUse;

    /**
     * Global options of the Bucket4j ProxyManager (e.g. bucket expiration, request timeout).
     * Can be overridden per filter or method.
     */
    @NotNull
    @Valid
    private ProxyManagerProperties proxy = new ProxyManagerProperties();

    /**
     * Defines the behaviour if the cache is not available or responds with an error (throw, allow, deny).
     * Can be overridden per filter or method.
     */
    @NotNull
    private CacheErrorStrategy onCacheError = CacheErrorStrategy.THROW;

    /**
     * The style of the rate limit HTTP response headers (legacy, ietf, both, none).
     * Can be overridden per filter.
     */
    @NotNull
    private RateLimitHeaderStyle headerStyle = RateLimitHeaderStyle.LEGACY;

    /**
     * Periodic removal of expired buckets for caches without automatic expiration (PostgreSQL).
     */
    @NotNull
    @Valid
    private ExpiredEntriesCleanupProperties expiredEntriesCleanup = new ExpiredEntriesCleanupProperties();

    /**
     * Configuration for the {@link RateLimiting} annotation on method level.
     */
    @NotNull
    private List<@NotNull @Valid MethodProperties> methods = new ArrayList<>();

    private boolean filterConfigCachingEnabled = false;

    /**
     * If Filter configuration caching is enabled, a cache with this name should exist, or it will cause an exception.
     */
    @NotBlank
    private String filterConfigCacheName = "filterConfigCache";


    @NotNull
    private List<@NotNull @Valid Bucket4JConfiguration> filters = new ArrayList<>();

    @AssertTrue(message = "FilterConfiguration caching is enabled, but not all filters have an identifier configured")
    public boolean isValidFilterIds() {
        return !filterConfigCachingEnabled || filters == null
                || filters.stream().filter(Objects::nonNull).noneMatch(filter -> filter.getId() == null);
    }

    /**
     * A list of default metric tags which should be applied to all filters
     */
    @NotNull
    private List<@NotNull @Valid MetricTag> defaultMetricTags = new ArrayList<>();

    /**
     * A list of default metric tags which should be applied to all methods.
     * Additional configuration is necessary as the evaluation context for resolving
     * tag expression is different from filters.
     */
    @NotNull
    private List<@NotNull @Valid MetricTag> defaultMethodMetricTags = new ArrayList<>();

    @NotBlank
    private String defaultHttpContentType = "application/json";

    @NotNull
    @EnumValue
    private HttpStatus defaultHttpStatusCode = HttpStatus.TOO_MANY_REQUESTS;

    /**
     * The HTTP content which should be used in case of rate limiting
     */
    private String defaultHttpResponseBody = "{ \"message\": \"Too many requests!\" }";


    public static String getPropertyPrefix() {
        return PROPERTY_PREFIX;
    }

}
