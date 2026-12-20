package com.giffing.bucket4j.spring.boot.starter.webflux.config;

import com.giffing.bucket4j.spring.boot.starter.webflux.predicates.WebfluxHeaderExecutePredicate;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.server.reactive.ServerHttpRequest;

@Configuration
@ComponentScan(basePackageClasses = WebfluxHeaderExecutePredicate.class)
@ConditionalOnClass(ServerHttpRequest.class)
public class WebfluxExecutePredicateConfiguration {
}
