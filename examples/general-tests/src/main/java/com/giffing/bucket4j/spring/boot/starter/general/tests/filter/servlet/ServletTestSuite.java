package com.giffing.bucket4j.spring.boot.starter.general.tests.filter.servlet;

import org.junit.platform.suite.api.SelectClasses;
import org.junit.platform.suite.api.Suite;

@Suite
@SelectClasses({
        ServletRateLimitTest.class,
        GreadyRefillSpeedTest.class,
        IntervalRefillSpeedTest.class,
        MaxWaitTimeTest.class,
        PostExecuteConditionTest.class,
        EmptyHttpResponseTest.class,
        ChangeResponseHttpStatusCodeTest.class,
        AddResponseHeaderTest.class,
        RateLimitHeaderStyleTest.class,
        SkipConditionTest.class,
        ExecuteConditionTest.class,
        ServletDryRunTest.class,
        Bucket4jDisabledTest.class
})
public class ServletTestSuite {
}
