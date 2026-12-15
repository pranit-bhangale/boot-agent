package com.boot.analytics.query.internal;

import org.springframework.boot.webmvc.autoconfigure.WebMvcRegistrations;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

/**
 * Registers {@link HttpQueryRequestMappingHandlerMapping} with Spring Boot WebMVC so
 * {@link com.boot.analytics.query.api.HttpQuery} works seamlessly alongside {@code @GetMapping} / {@code @PostMapping}.
 */
@Configuration
class HttpQueryWebMvcConfiguration {

    @Bean
    WebMvcRegistrations httpQueryWebMvcRegistrations() {
        return new WebMvcRegistrations() {
            @Override
            public RequestMappingHandlerMapping getRequestMappingHandlerMapping() {
                return new HttpQueryRequestMappingHandlerMapping();
            }
        };
    }
}
