package com.giffing.bucket4j.spring.boot.starter.general.tests.method.asyncfailure;

import com.giffing.bucket4j.spring.boot.starter.context.RateLimiting;

@RateLimiting(name = "async-startup-failure")
public class SyncMethodStartupFailureService {

    public String syncMethod() {
        return "result";
    }
}
