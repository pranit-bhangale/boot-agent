package com.boot.analytics.query.api;

import org.springframework.core.annotation.AliasFor;
import org.springframework.web.bind.annotation.RequestMapping;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Custom Spring MVC handler mapping annotation for HTTP {@code QUERY} requests
 * (draft-ietf-httpbis-safe-method-with-body), analogous to {@code @GetMapping} and {@code @PostMapping}.
 *
 * <p>Matched at runtime via {@code HttpQueryRequestMappingHandlerMapping} so controller methods
 * can accept a JSON query payload under the safe, idempotent {@code QUERY} HTTP verb.
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@RequestMapping
public @interface HttpQuery {

    /** Canonical custom HTTP method name handled by {@link HttpQuery}. */
    String HTTP_METHOD = "QUERY";

    @AliasFor(annotation = RequestMapping.class)
    String name() default "";

    @AliasFor(annotation = RequestMapping.class)
    String[] value() default {};

    @AliasFor(annotation = RequestMapping.class)
    String[] path() default {};

    @AliasFor(annotation = RequestMapping.class)
    String[] params() default {};

    @AliasFor(annotation = RequestMapping.class)
    String[] headers() default {};

    @AliasFor(annotation = RequestMapping.class)
    String[] consumes() default {};

    @AliasFor(annotation = RequestMapping.class)
    String[] produces() default {};
}
