package com.boot.analytics.query.internal;

import com.boot.analytics.query.api.HttpQuery;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import org.jspecify.annotations.NonNull;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.condition.RequestCondition;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.lang.reflect.Method;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Custom {@link RequestMappingHandlerMapping} enabling {@link HttpQuery} ({@code HTTP QUERY})
 * endpoints alongside standard Spring MVC mapping annotations.
 */
class HttpQueryRequestMappingHandlerMapping extends RequestMappingHandlerMapping {

    @Override
    protected RequestCondition<?> getCustomMethodCondition(@NonNull Method method) {
        if (AnnotatedElementUtils.hasAnnotation(method, HttpQuery.class)) return HttpQueryMethodCondition.QUERY;
        return null;
    }

    @Override
    protected HandlerMethod handleNoMatch(
            @NonNull Set<RequestMappingInfo> infos,
            @NonNull String lookupPath,
            @NonNull HttpServletRequest request
    ) throws ServletException {
        Set<String> allowedHttpQueryMethods = collectMatchingCustomMethods(infos, request);
        if (allowedHttpQueryMethods.isEmpty()) return super.handleNoMatch(infos, lookupPath, request);
        try {
            HandlerMethod fallback = super.handleNoMatch(infos, lookupPath, request);
            if (fallback == null) {
                throw new HttpRequestMethodNotSupportedException(request.getMethod(), allowedHttpQueryMethods);
            }
            return fallback;
        } catch (HttpRequestMethodNotSupportedException ex) {
            Set<String> merged = new LinkedHashSet<>(allowedHttpQueryMethods);
            if (ex.getSupportedMethods() != null) merged.addAll(Set.of(ex.getSupportedMethods()));
            throw new HttpRequestMethodNotSupportedException(request.getMethod(), merged);
        }
    }

    private static Set<String> collectMatchingCustomMethods(
            Set<RequestMappingInfo> infos, HttpServletRequest request
    ) {
        Set<String> methods = new LinkedHashSet<>();
        for (RequestMappingInfo info : infos) {
            if (info.getCustomCondition() instanceof HttpQueryMethodCondition customCondition
                    && nonMethodConditionsMatch(info, request)) {
                methods.add(customCondition.getHttpMethod());
            }
        }
        return methods;
    }

    private static boolean nonMethodConditionsMatch(RequestMappingInfo info, HttpServletRequest request) {
        return info.getActivePatternsCondition().getMatchingCondition(request) != null
                && info.getParamsCondition().getMatchingCondition(request) != null
                && info.getHeadersCondition().getMatchingCondition(request) != null
                && info.getConsumesCondition().getMatchingCondition(request) != null
                && info.getProducesCondition().getMatchingCondition(request) != null;
    }
}
