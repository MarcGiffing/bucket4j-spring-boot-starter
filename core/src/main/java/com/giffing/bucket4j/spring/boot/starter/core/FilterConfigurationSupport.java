package com.giffing.bucket4j.spring.boot.starter.core;

import com.giffing.bucket4j.spring.boot.starter.context.CacheErrorStrategy;
import com.giffing.bucket4j.spring.boot.starter.context.ExecutePredicate;
import com.giffing.bucket4j.spring.boot.starter.context.KeyFilter;
import com.giffing.bucket4j.spring.boot.starter.context.RateLimitHeaderStyle;
import com.giffing.bucket4j.spring.boot.starter.context.metrics.MetricHandler;
import com.giffing.bucket4j.spring.boot.starter.context.properties.Bucket4JBootProperties;
import com.giffing.bucket4j.spring.boot.starter.context.properties.Bucket4JConfiguration;
import com.giffing.bucket4j.spring.boot.starter.context.properties.FilterConfiguration;
import com.giffing.bucket4j.spring.boot.starter.core.cache.CacheManager;
import com.giffing.bucket4j.spring.boot.starter.core.cache.ProxyManagerWrapper;
import com.giffing.bucket4j.spring.boot.starter.core.service.RateLimitService;
import lombok.RequiredArgsConstructor;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Shared filter configuration operations for servlet and WebFlux.
 */
@RequiredArgsConstructor
public class FilterConfigurationSupport<R, P> {

    private final RateLimitService rateLimitService;

    private final CacheManager<String, Bucket4JConfiguration> configCacheManager;

    private final List<MetricHandler> metricHandlers;

    private final Map<String, ExecutePredicate<R>> executePredicates;

    public FilterConfiguration<R, P> buildFilterConfig(
            Bucket4JConfiguration config,
            ProxyManagerWrapper proxyWrapper) {
        return buildFilterConfig(config, proxyWrapper, CacheErrorStrategy.THROW);
    }

    /**
     * @param defaultOnCacheError the global cache error strategy which is used if the filter doesn't override it
     */
    public FilterConfiguration<R, P> buildFilterConfig(
            Bucket4JConfiguration config,
            ProxyManagerWrapper proxyWrapper,
            CacheErrorStrategy defaultOnCacheError) {
        return buildFilterConfig(config, proxyWrapper, defaultOnCacheError, RateLimitHeaderStyle.LEGACY);
    }

    /**
     * @param defaultOnCacheError the global cache error strategy which is used if the filter doesn't override it
     * @param defaultHeaderStyle  the global header style which is used if the filter doesn't override it
     */
    public FilterConfiguration<R, P> buildFilterConfig(
            Bucket4JConfiguration config,
            ProxyManagerWrapper proxyWrapper,
            CacheErrorStrategy defaultOnCacheError,
            RateLimitHeaderStyle defaultHeaderStyle) {

        var rateLimitConfig = RateLimitService.RateLimitConfig.<R>builder()
                .rateLimits(config.getRateLimits())
                .metricHandlers(metricHandlers)
                .executePredicates(executePredicates)
                .cacheName(config.getCacheName())
                .configVersion(config.getBucket4JVersionNumber())
                .keyFunction((rl, sr) -> {
                    KeyFilter<R> keyFilter = rateLimitService.getKeyFilter(config.getUrl(), rl);
                    return keyFilter.key(sr);
                })
                .metrics(config.getMetrics())
                .proxyWrapper(proxyWrapper)
                .onCacheError(Objects.requireNonNullElse(config.getOnCacheError(),
                        Objects.requireNonNullElse(defaultOnCacheError, CacheErrorStrategy.THROW)))
                .build();

        var rateLimitConfigResult = rateLimitService.<R, P>configureRateLimit(rateLimitConfig);

        FilterConfiguration<R, P> filterConfig = mapFilterConfiguration(config);
        filterConfig.setHeaderStyle(Objects.requireNonNullElse(config.getHeaderStyle(),
                Objects.requireNonNullElse(defaultHeaderStyle, RateLimitHeaderStyle.LEGACY)));
        rateLimitConfigResult.getRateLimitChecks().forEach(filterConfig::addRateLimitCheck);
        rateLimitConfigResult.getPostRateLimitChecks().forEach(filterConfig::addPostRateLimitCheck);

        return filterConfig;
    }


    private FilterConfiguration<R, P> mapFilterConfiguration(Bucket4JConfiguration config) {
        FilterConfiguration<R, P> filterConfig = new FilterConfiguration<>();
        filterConfig.setUrl(config.getUrl().strip());
        filterConfig.setOrder(config.getFilterOrder());
        filterConfig.setStrategy(config.getStrategy());
        filterConfig.setDryRun(config.isDryRun());
        filterConfig.setHttpContentType(config.getHttpContentType());
        filterConfig.setHttpResponseBody(config.getHttpResponseBody());
        filterConfig.setProblemDetail(Boolean.TRUE.equals(config.getProblemDetail()));
        filterConfig.setHttpStatusCode(config.getHttpStatusCode());
        filterConfig.setHideHttpResponseHeaders(config.getHideHttpResponseHeaders());
        filterConfig.setHttpResponseHeaders(config.getHttpResponseHeaders());
        filterConfig.setMetrics(config.getMetrics());
        return filterConfig;
    }


    /**
     * Try to load a filter configuration from the cache with the same id as the provided filter.
     * <p>
     * If caching is disabled or no matching filter is found, the provided filter will be added to the cache and returned to the caller.
     * If the provided filter has a higher version than the cached filter, the cache will be overridden and the provided filter will be returned.
     * If the cached filter has a higher or equal version, the cached filter will be returned.
     *
     * @param filter the Bucket4JConfiguration to find or update in the cache. The id of this filter should not be null.
     * @return returns the Bucket4JConfiguration with the highest version, either the cached or provided filter.
     */
    public Bucket4JConfiguration getOrUpdateConfigurationFromCache(Bucket4JConfiguration filter) {
        //if caching is disabled or if the filter does not have an id, return the provided filter
        if (this.configCacheManager == null || filter.getId() == null) return filter;

        return this.configCacheManager.updateIf(filter.getId(), filter,
                cached -> cached == null || cached.getBucket4JVersionNumber() < filter.getBucket4JVersionNumber());
    }

    /**
     * Sets the default Values form the {@link Bucket4JBootProperties} for the {@link Bucket4JConfiguration}
     *
     * @param properties which contains the defaults
     * @param filter     where  the defaults should be set
     */
    public void setDefaults(Bucket4JBootProperties properties, Bucket4JConfiguration filter) {
        rateLimitService.addDefaultMetricTags(properties, filter);
        if (filter.getProblemDetail() == null) {
            filter.setProblemDetail(properties.isDefaultProblemDetail());
        }
        if (!StringUtils.hasLength(filter.getHttpResponseBody())) {
            filter.setHttpResponseBody(properties.getDefaultHttpResponseBody());
        }
        if (!StringUtils.hasLength(filter.getHttpContentType())) {
            filter.setHttpContentType(properties.getDefaultHttpContentType());
        }
        if (filter.getHttpStatusCode() == null) {
            filter.setHttpStatusCode(properties.getDefaultHttpStatusCode());
        }
    }

}
