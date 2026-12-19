package com.giffing.bucket4j.spring.boot.starter.core.cache;

import com.giffing.bucket4j.spring.boot.starter.context.RateLimitResultWrapper;

@FunctionalInterface
public interface ProxyManagerWrapper {

    RateLimitResultWrapper tryConsumeAndReturnRemaining(ConsumeRequest request);
}