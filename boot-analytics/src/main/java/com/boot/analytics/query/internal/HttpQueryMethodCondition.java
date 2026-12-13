package com.boot.analytics.query.internal;

import com.boot.analytics.query.api.HttpQuery;
import jakarta.servlet.http.HttpServletRequest;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.springframework.web.cors.CorsUtils;
import org.springframework.web.servlet.mvc.condition.AbstractRequestCondition;

import java.util.Collection;
import java.util.Set;

/**
 * Custom Spring MVC {@link AbstractRequestCondition} matching a specific non-standard HTTP method
 * such as {@code QUERY}, including CORS preflight checks.
 */
final class HttpQueryMethodCondition extends AbstractRequestCondition<HttpQueryMethodCondition> {

    static final HttpQueryMethodCondition QUERY = new HttpQueryMethodCondition(HttpQuery.HTTP_METHOD);

    private final String httpMethod;

    HttpQueryMethodCondition(String httpMethod) {
        this.httpMethod = httpMethod;
    }

    String getHttpMethod() {
        return this.httpMethod;
    }

    @Override
    protected @NonNull Collection<String> getContent() {
        return Set.of(this.httpMethod);
    }

    @Override
    protected @NonNull String getToStringInfix() {
        return " && ";
    }

    @Override
    public @NonNull HttpQueryMethodCondition combine(@NonNull HttpQueryMethodCondition other) {
        return this.httpMethod.equalsIgnoreCase(other.httpMethod) ? this : other;
    }

    @Override
    public @Nullable HttpQueryMethodCondition getMatchingCondition(@NonNull HttpServletRequest request) {
        if (CorsUtils.isPreFlightRequest(request)) {
            String requestedMethod = request.getHeader("Access-Control-Request-Method");
            return this.httpMethod.equalsIgnoreCase(requestedMethod) ? this : null;
        }
        return this.httpMethod.equalsIgnoreCase(request.getMethod()) ? this : null;
    }

    @Override
    public int compareTo(@NonNull HttpQueryMethodCondition other, @NonNull HttpServletRequest request) {
        return this.httpMethod.compareToIgnoreCase(other.httpMethod);
    }
}
