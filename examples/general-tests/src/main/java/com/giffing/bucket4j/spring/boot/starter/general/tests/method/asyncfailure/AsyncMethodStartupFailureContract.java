package com.giffing.bucket4j.spring.boot.starter.general.tests.method.asyncfailure;

import java.util.concurrent.CompletableFuture;

public interface AsyncMethodStartupFailureContract {

    CompletableFuture<String> asyncMethod();
}
