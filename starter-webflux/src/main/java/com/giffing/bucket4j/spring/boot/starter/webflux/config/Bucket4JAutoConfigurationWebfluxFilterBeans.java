package com.giffing.bucket4j.spring.boot.starter.webflux.config;

import com.giffing.bucket4j.spring.boot.starter.context.Bucket4jConfigurationHolder;
import com.giffing.bucket4j.spring.boot.starter.context.RateLimitResponseCustomizer;
import com.giffing.bucket4j.spring.boot.starter.context.qualifier.Webflux;
import com.giffing.bucket4j.spring.boot.starter.webflux.DefaultWebfluxRateLimiterFilterFactory;
import com.giffing.bucket4j.spring.boot.starter.webflux.WebfluxRateLimiterFilterFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.beans.factory.ObjectProvider;
import tools.jackson.databind.ObjectMapper;

@Configuration
public class Bucket4JAutoConfigurationWebfluxFilterBeans {

	@Bean
	@Webflux
	public Bucket4jConfigurationHolder webfluxConfigurationHolder() {
		return new Bucket4jConfigurationHolder();
	}

	@Bean
	@Webflux
	@ConditionalOnMissingBean(WebfluxRateLimiterFilterFactory.class)
	public WebfluxRateLimiterFilterFactory webfluxRateLimiterFilterFactory(ObjectProvider<RateLimitResponseCustomizer> customizers,
																		  ObjectProvider<ObjectMapper> objectMapper) {
		return new DefaultWebfluxRateLimiterFilterFactory(customizers.orderedStream().toList(), objectMapper.getIfAvailable(ObjectMapper::new));
	}
}
