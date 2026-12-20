package ru.kafpin.eventplanner.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.NonNull;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.concurrent.TimeUnit;

@Slf4j
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RequestLoggingFilter extends OncePerRequestFilter {

    @Override
    protected void doFilterInternal(
            @NonNull HttpServletRequest request,
            @NonNull HttpServletResponse response,
            @NonNull FilterChain filterChain
    ) throws ServletException, IOException {
        long startTime = System.nanoTime();
        boolean completed = false;
        try {
            filterChain.doFilter(request, response);
            completed = true;
        } finally {
            int status = response.getStatus();
            if (!completed && !response.isCommitted() && status < HttpServletResponse.SC_BAD_REQUEST) {
                status = HttpServletResponse.SC_INTERNAL_SERVER_ERROR;
            }
            long duration = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startTime);
            log.info("Request: {} {} | Status: {} | Duration: {}ms",
                    request.getMethod(), request.getRequestURI(), status, duration);
        }
    }
}
