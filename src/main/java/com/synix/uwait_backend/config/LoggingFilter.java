package com.synix.uwait_backend.config;

import com.synix.uwait_backend.service.ApiLogService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;

/**
 * Assigns a per-request correlation ID, populates SLF4J MDC context (correlationId, user),
 * and logs API request/response lifecycle using appropriate log levels.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class LoggingFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(LoggingFilter.class);

    private final ApiLogService apiLogService;

    public LoggingFilter(ApiLogService apiLogService) {
        this.apiLogService = apiLogService;
    }

    public static final String CORRELATION_HEADER = "X-Correlation-ID";
    public static final String CORRELATION_ATTR = "CORRELATION_ID";
    public static final String MDC_CORRELATION_KEY = "correlationId";
    public static final String MDC_USER_KEY = "user";

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain)
            throws ServletException, IOException {

        String correlationId = request.getHeader(CORRELATION_HEADER);
        if (correlationId == null || correlationId.isBlank()) {
            correlationId = UUID.randomUUID().toString();
        } else {
            // Sanitize incoming header to prevent log injection
            correlationId = correlationId.replaceAll("[^a-zA-Z0-9\\-_.]", "");
            if (correlationId.isBlank() || correlationId.length() > 64) {
                correlationId = UUID.randomUUID().toString();
            }
        }

        MDC.put(MDC_CORRELATION_KEY, correlationId);
        MDC.put(MDC_USER_KEY, "anonymous");
        request.setAttribute(CORRELATION_ATTR, correlationId);
        response.setHeader(CORRELATION_HEADER, correlationId);

        long startTime = System.currentTimeMillis();
        log.debug("Incoming request: {} {}", request.getMethod(), request.getRequestURI());

        try {
            filterChain.doFilter(request, response);
        } finally {
            Authentication auth = SecurityContextHolder.getContext().getAuthentication();
            String userEmail = "anonymous";
            if (auth != null && auth.isAuthenticated() && !"anonymousUser".equals(auth.getName())) {
                userEmail = auth.getName();
                MDC.put(MDC_USER_KEY, userEmail);
            }

            long duration = System.currentTimeMillis() - startTime;
            int status = response.getStatus();
            String errorMessage = (String) request.getAttribute("ERROR_MESSAGE");
            String logLevel;

            if (status >= 500) {
                logLevel = "ERROR";
                log.error("{} {} -> {} ({} ms) | {}",
                        request.getMethod(), request.getRequestURI(), status, duration,
                        errorMessage != null ? errorMessage : "Server Error");
            } else if (status >= 400) {
                logLevel = "WARN";
                log.warn("{} {} -> {} ({} ms) | {}",
                        request.getMethod(), request.getRequestURI(), status, duration,
                        errorMessage != null ? errorMessage : "Client Error");
            } else {
                logLevel = "INFO";
                log.info("{} {} -> {} ({} ms)",
                        request.getMethod(), request.getRequestURI(), status, duration);
            }

            String forwardedFor = request.getHeader("X-Forwarded-For");
            String clientIp = (forwardedFor != null && !forwardedFor.isBlank())
                    ? forwardedFor.split(",")[0].trim()
                    : request.getRemoteAddr();

            apiLogService.logAsync(
                    correlationId,
                    userEmail,
                    request.getMethod(),
                    request.getRequestURI(),
                    status,
                    duration,
                    logLevel,
                    errorMessage,
                    clientIp
            );

            MDC.clear();
        }
    }
}
