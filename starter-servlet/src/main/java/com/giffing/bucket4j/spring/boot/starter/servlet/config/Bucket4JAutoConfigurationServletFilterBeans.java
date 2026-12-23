package com.giffing.bucket4j.spring.boot.starter.servlet.config;

import com.giffing.bucket4j.spring.boot.starter.context.Bucket4jConfigurationHolder;
import com.giffing.bucket4j.spring.boot.starter.context.RateLimitResponseCustomizer;
import com.giffing.bucket4j.spring.boot.starter.context.qualifier.Servlet;
import com.giffing.bucket4j.spring.boot.starter.servlet.DefaultServletRateLimiterFilterFactory;
import com.giffing.bucket4j.spring.boot.starter.servlet.ServletRateLimiterFilterFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.beans.factory.ObjectProvider;
import tools.jackson.databind.ObjectMapper;

@Configuration
public class Bucket4JAutoConfigurationServletFilterBeans {

	@Bean
	@Servlet
	public Bucket4jConfigurationHolder servletConfigurationHolder() {
		return new Bucket4jConfigurationHolder();
	}

	@Bean
	@Servlet
	@ConditionalOnMissingBean(ServletRateLimiterFilterFactory.class)
	public ServletRateLimiterFilterFactory servletRateLimiterFilterFactory(ObjectProvider<RateLimitResponseCustomizer> customizers,
																		  ObjectProvider<ObjectMapper> objectMapper) {
		return new DefaultServletRateLimiterFilterFactory(customizers.orderedStream().toList(), objectMapper.getIfAvailable(ObjectMapper::new));
	}
}
