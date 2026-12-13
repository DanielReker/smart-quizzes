package io.github.danielreker.smartquizzes.config.auth;

import io.github.danielreker.smartquizzes.model.auth.SessionAuthenticationToken;
import io.github.danielreker.smartquizzes.services.auth.UserSessionService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.NonNull;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

@RequiredArgsConstructor
@Component
public class BearerTokenFilter extends OncePerRequestFilter {

    private static final String BEARER_PREFIX = "Bearer ";

    private final UserSessionService userSessionService;

    @Override
    protected void doFilterInternal(
            @NonNull HttpServletRequest request,
            @NonNull HttpServletResponse response,
            @NonNull FilterChain filterChain
    ) throws ServletException, IOException {
        final String header = request.getHeader(HttpHeaders.AUTHORIZATION);

        if (header != null && header.regionMatches(true, 0, BEARER_PREFIX, 0, BEARER_PREFIX.length())) {
            final String rawToken = header.substring(BEARER_PREFIX.length());

            try {
                userSessionService
                        .authenticate(rawToken)
                        .map(SessionAuthenticationToken::new)
                        .ifPresent(auth ->
                                SecurityContextHolder
                                        .getContext()
                                        .setAuthentication(auth)
                        );
            } catch (IllegalArgumentException e) {
                response.setStatus(HttpStatus.BAD_REQUEST.value());
                return;
            }
        }

        filterChain.doFilter(request, response);
    }
}
