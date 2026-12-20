package com.giffing.bucket4j.spring.boot.starter.examples.hazelcast;

import com.giffing.bucket4j.spring.boot.starter.general.tests.filter.servlet.ServletTestSuite;
import com.giffing.bucket4j.spring.boot.starter.general.tests.filter.servlet.ServletUpdateFilterTestSuite;
import com.giffing.bucket4j.spring.boot.starter.general.tests.method.async.AsyncMethodTestSuite;
import org.junit.platform.suite.api.SelectClasses;
import org.junit.platform.suite.api.Suite;

@Suite
@SelectClasses({
        ServletTestSuite.class,
        ServletUpdateFilterTestSuite.class,
        AsyncMethodTestSuite.class
})
public class HazelcastGeneralSuite {
}
