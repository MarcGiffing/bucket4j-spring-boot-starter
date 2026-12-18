package com.giffing.bucket4j.spring.boot.starter.core.service;

import com.giffing.bucket4j.spring.boot.starter.context.ExpressionParams;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.expression.spel.standard.SpelExpressionParser;

import static org.assertj.core.api.Assertions.assertThat;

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
}
