package com.giffing.bucket4j.spring.boot.starter.general.tests.method.asyncfailure;

import com.giffing.bucket4j.spring.boot.starter.context.RateLimiting;

import java.util.concurrent.CompletableFuture;

public class AsyncMethodStartupFailureService implements AsyncMethodStartupFailureContract {

    @RateLimiting(name = "async-startup-failure")
    @Override
    public CompletableFuture<String> asyncMethod() {
        return CompletableFuture.completedFuture("result");
    }
}
