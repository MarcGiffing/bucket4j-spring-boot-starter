package com.giffing.bucket4j.spring.boot.starter.async.aop.aspect;

@FunctionalInterface
public interface ImperativeTransactionState {

    boolean isTransactionActive();
}
