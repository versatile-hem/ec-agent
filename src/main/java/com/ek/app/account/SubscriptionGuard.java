package com.ek.app.account;

import org.springframework.context.annotation.Configuration;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;

/**
 * The profit calculator (everything under /api/pnl) is free for everyone, forever, and is never blocked here.
 * Order and label automation (/api/autolabel) is the paid part: when its 15 day trial or a paid period has ended it becomes
 * read-only. Reads still work, anything that changes settings or starts work answers 402 with a plain message.
 * Staff are never blocked.
 */
@Component
@RequiredArgsConstructor
public class SubscriptionGuard implements HandlerInterceptor {

    private final CurrentAccount current;
    private final SubscriptionService subscriptions;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        String m = request.getMethod();
        if ("GET".equals(m) || "HEAD".equals(m) || "OPTIONS".equals(m)) return true;
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || "anonymousUser".equals(auth.getName())) return true; // security answers 401/403
        subscriptions.requireEntitled(current.get());
        return true;
    }

    @Configuration
    @RequiredArgsConstructor
    static class Registration implements WebMvcConfigurer {
        private final SubscriptionGuard guard;

        @Override
        public void addInterceptors(InterceptorRegistry registry) {
            registry.addInterceptor(guard).addPathPatterns("/api/autolabel/**");
        }
    }
}
