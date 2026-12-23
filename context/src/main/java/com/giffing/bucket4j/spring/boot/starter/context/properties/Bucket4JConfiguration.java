package com.giffing.bucket4j.spring.boot.starter.context.properties;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.giffing.bucket4j.spring.boot.starter.context.CacheErrorStrategy;
import com.giffing.bucket4j.spring.boot.starter.context.FilterMethod;
import com.giffing.bucket4j.spring.boot.starter.context.RateLimitConditionMatchingStrategy;
import com.giffing.bucket4j.spring.boot.starter.context.RateLimitHeaderStyle;
import com.giffing.bucket4j.spring.boot.starter.context.constraintvalidations.ValidPredicateNames;
import com.giffing.bucket4j.spring.boot.starter.context.converter.EnumValue;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.Data;
import lombok.ToString;
import org.springframework.core.Ordered;
import org.springframework.http.HttpStatus;
import org.springframework.util.StringUtils;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

@Data
@ToString
@ValidPredicateNames
public class Bucket4JConfiguration implements Serializable {

    /**
     * The cache name. Should be provided or an exception is thrown
     */
    @NotBlank
    private String cacheName = "buckets";

    /**
     * The default {@link FilterMethod} is {@link FilterMethod#SERVLET}
     */
    @NotNull
    private FilterMethod filterMethod = FilterMethod.SERVLET;

    /**
     * The default strategy is {@link RateLimitConditionMatchingStrategy#FIRST}.
     */
    @NotNull
    private RateLimitConditionMatchingStrategy strategy = RateLimitConditionMatchingStrategy.FIRST;

    /**
     * Evaluates the limit without rejecting requests.
     */
    private boolean dryRun;

    /**
     * The URL to which the filter should be registered
     */
    @NotBlank
    private String url = ".*";

    @AssertTrue(message = "Invalid filter URL regex pattern.")
    @JsonIgnore
    public boolean isUrlValid() {
        if (url == null) {
            return true;
        }
        try {
            Pattern.compile(url);
            return !url.equals("/*");
        } catch (PatternSyntaxException e) {
            return false;
        }
    }

    /**
     * The filter order has a default of the highest precedence reduced by 10
     */
    @NotNull
    private Integer filterOrder = Ordered.HIGHEST_PRECEDENCE + 10;

    @NotEmpty
    private List<@NotNull @Valid RateLimit> rateLimits = new ArrayList<>();

    /**
     * The HTTP Content-Type which should be returned
     */
    private String httpContentType;

    /**
     * The HTTP status code which should be returned when limiting the rate.
     */
    @EnumValue
    private HttpStatus httpStatusCode;

    /**
     * The HTTP content which should be used in case of rate limiting
     */
    private String httpResponseBody;

    /**
     * Overrides the default problem detail response setting for this filter.
     */
    private Boolean problemDetail;

    /**
     * Hides the HTTP response headers
     * x-rate-limit-remaining
     * x-rate-limit-retry-after-seconds
     * <p>
     * It does not effect custom defined httpResponseHeaders.
     */
    @NotNull
    private Boolean hideHttpResponseHeaders = Boolean.FALSE;

    private Map<String, String> httpResponseHeaders = new HashMap<>();

    /**
     * Overrides the global style of the rate limit headers ({@code bucket4j.header-style}) for this filter.
     * Has no effect if {@link #hideHttpResponseHeaders} is true.
     */
    private RateLimitHeaderStyle headerStyle;

    @NotNull
    @Valid
    private Metrics metrics = new Metrics();

    /**
     * Overrides the global ProxyManager options ({@code bucket4j.proxy}) for this filter.
     */
    @Valid
    private ProxyManagerProperties proxy;

    /**
     * Overrides the global cache error behaviour ({@code bucket4j.on-cache-error}) for this filter.
     */
    private CacheErrorStrategy onCacheError;

    /**
     * This identifier is used for saving and retrieving configurations in the cache.
     * Setting the id is mandatory when configuration caching is enabled.
     */
    private String id;

    public void setId(String id) {
        if (StringUtils.hasText(id)) {
            this.id = id.trim();
        }
    }

    /**
     * This version number is intended to be managed by the application.properties and for configuration changes by external systems during runtime.
     * The version is only relevant for filters that hava their identifier set, and defaults to 1 if not configured.
     * <p>
     * The value is maxed at 92 million, since it is combined with the minor version into a single Long and cannot exceed the Long max value.
     */
    @Min(1)
    @Max(92000000L)
    private long majorVersion = 1;

    /**
     * This version number is intended for internal configuration updates during runtime, for example based on CPU-usage of the system,
     * and usually does not need to be configured in the application.properties.
     * The version is only relevant for filters that hava their identifier set, and defaults to 1 if not configured.
     * <p>
     * The value is maxed at 99 billion, since it is combined with the major version into a single Long version and cannot exceed the Long max value.
     */
    @Min(1)
    @Max(99999999999L)
    private long minorVersion = 1;

    @JsonIgnore
    public long getBucket4JVersionNumber() {
        return (majorVersion * 100000000000L) + minorVersion;
    }
}