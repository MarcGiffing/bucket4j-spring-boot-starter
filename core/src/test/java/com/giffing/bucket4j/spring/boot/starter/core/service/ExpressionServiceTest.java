package com.giffing.bucket4j.spring.boot.starter.core.service;

import com.giffing.bucket4j.spring.boot.starter.context.ExpressionParams;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.expression.spel.standard.SpelExpressionParser;
import reactor.core.publisher.Mono;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ExpressionServiceTest {

    @Test
    void parseString_usesRootObjectAndParameters() {
        var service = new ExpressionService(new SpelExpressionParser(), new DefaultListableBeanFactory());
        var params = new ExpressionParams<>("request").addParam("user", "alice");

        assertThat(service.parseString("'User ' + #user + ' sent ' + #root", params))
                .isEqualTo("User alice sent request");
    }

    @Test
    void parseBoolean_evaluatesExpressionUsingRootObjectAndParameters() {
        var service = new ExpressionService(new SpelExpressionParser(), new DefaultListableBeanFactory());
        var params = new ExpressionParams<>("request").addParam("allowed", true);

        assertThat(service.parseBoolean("#allowed and #root == 'request'", params)).isTrue();
        assertThat(service.parseBoolean("false", params)).isFalse();
    }

    @Test
    void parseString_resolvesBeansFromBeanFactory() {
        var beanFactory = new DefaultListableBeanFactory();
        beanFactory.registerSingleton("prefix", "Hello ");
        var service = new ExpressionService(new SpelExpressionParser(), beanFactory);

        assertThat(service.parseString("@prefix + #name", new ExpressionParams<>("request").addParam("name", "alice")))
                .isEqualTo("Hello alice");
    }

    @Test
    void parse_reactive_string_uses_subscriber_context_and_converts_synchronous_values() {
        var beanFactory = new DefaultListableBeanFactory();
        beanFactory.registerSingleton("keyService", new KeyService());
        var service = new ExpressionService(new SpelExpressionParser(), beanFactory);
        var params = new ExpressionParams<>("request");

        assertThat(service.parseReactiveString("@keyService.username()", params)
                .contextWrite(context -> context.put("user", "alice")).block()).isEqualTo("alice");
        assertThat(service.parseReactiveString("123", params).block()).isEqualTo("123");
        assertThat(service.parseReactiveString("null", params).block()).isNull();
        assertThat(service.parseReactiveString("@keyService.empty()", params).block()).isNull();
        assertThatThrownBy(() -> service.parseReactiveString("@keyService.failure()", params).block())
                .isInstanceOf(IllegalStateException.class).hasMessage("key failed");
    }

    public static class KeyService {
        public Mono<String> username() {
            return Mono.deferContextual(context -> Mono.just(context.get("user")));
        }

        public Mono<String> empty() {
            return Mono.empty();
        }

        public Mono<String> failure() {
            return Mono.error(new IllegalStateException("key failed"));
        }
    }
}
