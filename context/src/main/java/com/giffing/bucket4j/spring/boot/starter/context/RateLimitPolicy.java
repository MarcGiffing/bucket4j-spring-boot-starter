package com.giffing.bucket4j.spring.boot.starter.context;

import com.giffing.bucket4j.spring.boot.starter.context.properties.BandWidth;
import lombok.NonNull;

import java.time.Duration;
import java.util.*;

/**
 * The quota policy of a bandwidth which is published in the IETF RateLimit-Policy header.
 *
 * @param name   the unique name of the policy within a rate limit
 * @param quota  the refill capacity of the bandwidth (the capacity if no refill capacity is configured)
 * @param window the refill period of the bandwidth
 */
public record RateLimitPolicy(@NonNull String name, long quota, @NonNull Duration window) {

    /**
     * Creates a policy for each bandwidth. The name is the id of the bandwidth or generated from
     * quota and window (e.g. 100-in-60s). Duplicated names are made unique with a suffix (e.g. -2).
     */
    public static List<RateLimitPolicy> of(List<BandWidth> bandwidths) {
        Set<String> usedNames = new HashSet<>();
        List<RateLimitPolicy> policies = new ArrayList<>();
        for (BandWidth bandwidth : bandwidths) {
            var window = Duration.of(bandwidth.getTime(), bandwidth.getUnit());
            // the sustained quota is the refilled amount per window, the capacity only limits bursts
            long quota = bandwidth.getRefillCapacity() != null ? bandwidth.getRefillCapacity() : bandwidth.getCapacity();
            var baseName = toPrintableAscii(bandwidth.getId());
            if (baseName.isEmpty()) {
                baseName = quota + "-in-" + format(window);
            }
            var name = baseName;
            for (int i = 2; !usedNames.add(name.toLowerCase(Locale.ROOT)); i++) {
                name = baseName + "-" + i;
            }
            policies.add(new RateLimitPolicy(name, quota, window));
        }
        return List.copyOf(policies);
    }

    /**
     * Structured field strings (RFC 9651) only allow printable ASCII characters. Other characters are removed
     * before making the names unique, so that the names are also unique in the HTTP header.
     */
    private static String toPrintableAscii(String value) {
        if (value == null) {
            return "";
        }
        var sb = new StringBuilder();
        value.chars().filter(c -> c >= 0x20 && c <= 0x7E).forEach(c -> sb.append((char) c));
        return sb.toString();
    }

    private static String format(Duration window) {
        if (window.toNanos() % 1_000_000_000L == 0) {
            return window.toSeconds() + "s";
        }
        if (window.toNanos() % 1_000_000L == 0) {
            return window.toMillis() + "ms";
        }
        return window.toNanos() + "ns";
    }
}
