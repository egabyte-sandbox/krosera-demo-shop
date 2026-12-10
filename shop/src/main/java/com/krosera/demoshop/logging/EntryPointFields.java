package com.krosera.demoshop.logging;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * The entry point of a record under the OpenTelemetry names (Graylog stores dots as underscores): the HTTP method and
 * route template, or the messaging system and destination. The log platform links problems to entry points by these.
 */
@Configuration
public class EntryPointFields implements WebMvcConfigurer {

    private static final String METHOD = "http_request_method";
    private static final String ROUTE = "http_route";
    private static final String SYSTEM = "messaging_system";
    private static final String DESTINATION = "messaging_destination_name";

    /** Marks the lines of the current thread as coming from a message destination until the thread's MDC is cleared. */
    public static void messaging(String system, String destination) {
        MDC.put(SYSTEM, system);
        MDC.put(DESTINATION, destination);
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new HandlerInterceptor() {
            @Override
            public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
                Object route = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
                if (handler instanceof HandlerMethod && route != null) {
                    // RequestLogFilter clears the MDC after the request, so the fields also reach the exception handlers.
                    MDC.put(METHOD, request.getMethod());
                    MDC.put(ROUTE, route.toString());
                }
                return true;
            }
        });
    }
}
