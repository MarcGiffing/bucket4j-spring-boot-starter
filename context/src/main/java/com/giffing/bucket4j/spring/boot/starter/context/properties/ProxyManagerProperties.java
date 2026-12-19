package com.giffing.bucket4j.spring.boot.starter.context.properties;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.giffing.bucket4j.spring.boot.starter.context.ExpirationStrategy;
import jakarta.validation.Valid;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.time.Duration;

/**
 * Options of the Bucket4j ProxyManager which is responsible to store the buckets in the cache.
 * <p>
 * The global configuration ({@code bucket4j.proxy}) can be overridden per filter or method.
 * Unset values ({@code null}) are inherited from the global configuration.
 */
@Data
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
public class ProxyManagerProperties implements Serializable {

    /**
     * Defines when unused buckets are removed from the cache.
     */
    @Valid
    private Expiration expiration;

    /**
     * Timeout for remote operations against the cache. If not set, no timeout is applied.
     */
    private Duration requestTimeout;

    @Data
    @Builder(toBuilder = true)
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Expiration implements Serializable {

        /**
         * The expiration strategy. Defaults to {@link ExpirationStrategy#DEFAULT}.
         */
        private ExpirationStrategy strategy;

        /**
         * {@link ExpirationStrategy#REFILL_UP_TO_MAX}: time to keep the bucket after it is fully refilled.
         * {@link ExpirationStrategy#FIXED_TTL}: time to live of the bucket.
         */
        private Duration duration;
    }

    @JsonIgnore
    public ExpirationStrategy getEffectiveExpirationStrategy() {
        return expiration != null && expiration.getStrategy() != null
                ? expiration.getStrategy()
                : ExpirationStrategy.DEFAULT;
    }

    @JsonIgnore
    public Duration getExpirationDuration() {
        return expiration != null ? expiration.getDuration() : null;
    }

    /**
     * @return true if at least one option differs from the default behaviour of the cache implementation
     */
    public boolean hasCustomSettings() {
        return getEffectiveExpirationStrategy() != ExpirationStrategy.DEFAULT || requestTimeout != null;
    }

    /**
     * Merges the given override into the defaults. Values of the override take precedence,
     * missing values are taken from the defaults. The given objects are not modified.
     */
    public static ProxyManagerProperties merge(ProxyManagerProperties defaults, ProxyManagerProperties override) {
        var base = defaults != null ? defaults : new ProxyManagerProperties();
        var custom = override != null ? override : new ProxyManagerProperties();
        var baseExpiration = base.getExpiration() != null ? base.getExpiration() : new Expiration();
        var customExpiration = custom.getExpiration() != null ? custom.getExpiration() : new Expiration();

        var expiration = Expiration.builder()
                .strategy(firstNonNull(customExpiration.getStrategy(), baseExpiration.getStrategy()))
                .duration(firstNonNull(customExpiration.getDuration(), baseExpiration.getDuration()))
                .build();
        return ProxyManagerProperties.builder()
                .expiration(expiration)
                .requestTimeout(firstNonNull(custom.getRequestTimeout(), base.getRequestTimeout()))
                .build();
    }

    private static <T> T firstNonNull(T first, T second) {
        return first != null ? first : second;
    }

}
