package com.lumora.infrastructure.security;

import java.io.IOException;
import java.time.Clock;
import com.lumora.adapters.in.rest.ApiError;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.UrlPathHelper;

@Component
public class AuthRateLimitFilter extends OncePerRequestFilter {
    private static final Logger LOG = LoggerFactory.getLogger(AuthRateLimitFilter.class);
    private final FixedWindowRateLimiter login;
    private final FixedWindowRateLimiter registration;
    private final SecurityProblemWriter problems;

    public AuthRateLimitFilter(RateLimitSettings settings, Clock clock, SecurityProblemWriter problems) {
        this.login = new FixedWindowRateLimiter(settings.loginAttempts(), settings.loginWindowSeconds(), settings.maxEntries(), clock);
        this.registration = new FixedWindowRateLimiter(settings.registerAttempts(), settings.registerWindowSeconds(), settings.maxEntries(), clock);
        this.problems = problems;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String path = UrlPathHelper.defaultInstance.getPathWithinApplication(request);
        FixedWindowRateLimiter limiter = null;
        if ("POST".equals(request.getMethod())) {
            if ("/api/auth/login".equals(path)) limiter = login;
            if ("/api/auth/register".equals(path)) limiter = registration;
        }
        // Only the socket peer is trusted; X-Forwarded-For cannot bypass local limits.
        long wait = limiter == null ? 0 : limiter.acquire(request.getRemoteAddr());
        if (wait > 0) {
            LOG.warn("Authentication rate limit exceeded");
            response.setHeader("Retry-After", Long.toString(wait));
            problems.write(request, response, ApiError.AUTH_RATE_LIMITED);
            return;
        }
        chain.doFilter(request, response);
    }
}
