package com.giffing.bucket4j.spring.boot.starter.core.header;

import com.giffing.bucket4j.spring.boot.starter.context.RateLimitHeaderStyle;
import com.giffing.bucket4j.spring.boot.starter.context.RateLimitPolicy;
import com.giffing.bucket4j.spring.boot.starter.context.RateLimitResult;
import lombok.experimental.UtilityClass;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * Calculates the rate limit HTTP response headers for the servlet and webflux filters.
 */
@UtilityClass
public class RateLimitHeaders {

    public static final String X_RATE_LIMIT_REMAINING = "X-Rate-Limit-Remaining";
    public static final String X_RATE_LIMIT_RETRY_AFTER_SECONDS = "X-Rate-Limit-Retry-After-Seconds";
    public static final String RETRY_AFTER = "Retry-After";
    public static final String RATE_LIMIT = "RateLimit";
    public static final String RATE_LIMIT_POLICY = "RateLimit-Policy";

    private static final long NANOS_PER_SECOND = TimeUnit.SECONDS.toNanos(1);

    /**
     * Headers of a request which is not rate limited.
     */
    public static Map<String, String> forConsumed(RateLimitHeaderStyle style, RateLimitResult result) {
        Map<String, String> headers = new LinkedHashMap<>();
        if (isLegacy(style)) {
            headers.put(X_RATE_LIMIT_REMAINING, String.valueOf(result.getRemainingTokens()));
        }
        if (isIetf(style)) {
            putIetfHeaders(headers, result);
        }
        return headers;
    }

    /**
     * Headers of a request which is rejected by the rate limit.
     */
    public static Map<String, String> forRejected(RateLimitHeaderStyle style, RateLimitResult result) {
        Map<String, String> headers = new LinkedHashMap<>();
        var nanosToWaitForRefill = result.getNanosToWaitForRefill();
        if (isLegacy(style)) {
            headers.put(X_RATE_LIMIT_RETRY_AFTER_SECONDS, String.valueOf(TimeUnit.NANOSECONDS.toSeconds(nanosToWaitForRefill)));
        }
        if (style != RateLimitHeaderStyle.NONE && nanosToWaitForRefill > 0) {
            headers.put(RETRY_AFTER, String.valueOf(ceilSeconds(nanosToWaitForRefill)));
        }
        if (isIetf(style)) {
            putIetfHeaders(headers, result);
        }
        return headers;
    }

    private static void putIetfHeaders(Map<String, String> headers, RateLimitResult result) {
        var policies = result.getPolicies();
        if (policies == null || policies.isEmpty()) {
            return;
        }
        headers.put(RATE_LIMIT_POLICY, policies.stream()
                .map(RateLimitHeaders::policyItem)
                .collect(Collectors.joining(", ")));
        // Bucket4j only provides the remaining tokens and the reset time of the whole bucket (over all bandwidths).
        // These values are only exact for a single bandwidth, so the RateLimit field is omitted for multiple bandwidths.
        if (policies.size() > 1) {
            return;
        }
        var policy = policies.get(0);
        var available = Math.max(0, result.getRemainingTokens());
        var resetNanos = result.getNanosToWaitForReset();
        var window = resetNanos > 0 ? ";w=" + ceilSeconds(resetNanos) : "";
        headers.put(RATE_LIMIT, quote(policy.name()) + ";a=" + available + window);
    }

    private static String policyItem(RateLimitPolicy policy) {
        var item = quote(policy.name()) + ";q=" + policy.quota();
        var windowNanos = policy.window().toNanos();
        // the window must be a positive integer of seconds and is omitted for other windows (e.g. 500ms)
        if (windowNanos > 0 && windowNanos % NANOS_PER_SECOND == 0) {
            item += ";w=" + windowNanos / NANOS_PER_SECOND;
        }
        return item;
    }

    /**
     * Creates a structured field string (RFC 9651) which only allows printable ASCII characters.
     */
    private static String quote(String value) {
        var sb = new StringBuilder("\"");
        value.chars()
                .filter(c -> c >= 0x20 && c <= 0x7E)
                .forEach(c -> {
                    if (c == '"' || c == '\\') {
                        sb.append('\\');
                    }
                    sb.append((char) c);
                });
        return sb.append('"').toString();
    }

    private static long ceilSeconds(long nanos) {
        return nanos / NANOS_PER_SECOND + (nanos % NANOS_PER_SECOND == 0 ? 0 : 1);
    }

    private static boolean isLegacy(RateLimitHeaderStyle style) {
        return style == RateLimitHeaderStyle.LEGACY || style == RateLimitHeaderStyle.BOTH;
    }

    private static boolean isIetf(RateLimitHeaderStyle style) {
        return style == RateLimitHeaderStyle.IETF || style == RateLimitHeaderStyle.BOTH;
    }
}
