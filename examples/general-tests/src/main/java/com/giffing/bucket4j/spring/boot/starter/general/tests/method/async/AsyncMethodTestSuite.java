package com.giffing.bucket4j.spring.boot.starter.general.tests.method.async;

import com.giffing.bucket4j.spring.boot.starter.general.tests.method.asyncfailure.AsyncMethodStartupFailureTest;
import org.junit.platform.suite.api.SelectClasses;
import org.junit.platform.suite.api.Suite;

@Suite
@SelectClasses({
        AsyncMethodRateLimitTest.class,
        AsyncMethodDryRunTest.class,
        AsyncMethodStartupFailureTest.class
})
public class AsyncMethodTestSuite {
}
