package com.giffing.bucket4j.spring.boot.starter.core.service;

import com.giffing.bucket4j.spring.boot.starter.context.ExpressionParams;
import com.giffing.bucket4j.spring.boot.starter.context.properties.RateLimit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.expression.spel.standard.SpelExpressionParser;
import reactor.core.publisher.Mono;

import java.util.concurrent.atomic.AtomicBoolean;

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

        assertThat(key(service, "@keyService.username()", params)
                .contextWrite(context -> context.put("user", "alice")).block()).isEqualTo("/-alice");
        assertThat(key(service, "123", params).block()).isEqualTo("/-123");
        assertThat(key(service, "null", params).block()).isEqualTo("/-null");
        assertThat(key(service, "@keyService.empty()", params).block()).isEqualTo("/-null");
        assertThatThrownBy(() -> key(service, "@keyService.failure()", params).block())
                .isInstanceOf(IllegalStateException.class).hasMessage("key failed");
    }

    @Test
    void should_defer_and_cancel_reactive_key_resolution() {
        var beanFactory = new DefaultListableBeanFactory();
        var keyService = new KeyService();
        beanFactory.registerSingleton("keyService", keyService);
        var service = new ExpressionService(new SpelExpressionParser(), beanFactory);
        var result = key(service, "@keyService.pending()", new ExpressionParams<>("request"));

        assertThat(keyService.subscribed).isFalse();
        var subscription = result.subscribe();
        assertThat(keyService.subscribed).isTrue();
        subscription.dispose();
        assertThat(keyService.cancelled).isTrue();
    }

    private Mono<String> key(ExpressionService service, String expression, ExpressionParams<String> params) {
        return ReactiveKeySupport.key(service, "/", RateLimit.builder().cacheKey(expression).build(), params);
    }

    public static class KeyService {
        private final AtomicBoolean subscribed = new AtomicBoolean();
        private final AtomicBoolean cancelled = new AtomicBoolean();

        public Mono<String> username() {
            return Mono.deferContextual(context -> Mono.just(context.get("user")));
        }

        public Mono<String> empty() {
            return Mono.empty();
        }

        public Mono<String> failure() {
            return Mono.error(new IllegalStateException("key failed"));
        }

        public Mono<String> pending() {
            return Mono.<String>never().doOnSubscribe(ignored -> subscribed.set(true))
                    .doOnCancel(() -> cancelled.set(true));
        }
    }
}
