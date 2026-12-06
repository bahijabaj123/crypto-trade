package com.cryptotrade.backend.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/** Ajoute les en-tetes de securite HTTP usuels a toutes les reponses de l'API. */
@Component
public class EnTetesSecuriteFilter extends OncePerRequestFilter {

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws ServletException, IOException {
        res.setHeader("X-Content-Type-Options", "nosniff");
        res.setHeader("X-Frame-Options", "DENY");
        res.setHeader("Referrer-Policy", "no-referrer");
        res.setHeader("Permissions-Policy", "camera=(), microphone=(), geolocation=()");
        String uri = req.getRequestURI();
        if (uri.startsWith("/api/auth") || uri.startsWith("/api/admin")) {
            res.setHeader("Cache-Control", "no-store");   // jamais de mise en cache des reponses sensibles
        }
        chain.doFilter(req, res);
    }
}
