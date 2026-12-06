package com.cryptotrade.backend.security;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/** Adresse IP de la personne qui fait la requete en cours. */
public final class AdresseClient {

    private AdresseClient() { }

    /**
     * Derriere le proxy de Render, l'en-tete X-Forwarded-For se termine par l'adresse vue par le proxy :
     * c'est la derniere valeur qui est fiable (les precedentes peuvent etre inventees par le client).
     */
    public static String courante() {
        RequestAttributes attrs = RequestContextHolder.getRequestAttributes();
        if (attrs instanceof ServletRequestAttributes sra) {
            HttpServletRequest req = sra.getRequest();
            String xff = req.getHeader("X-Forwarded-For");
            if (xff != null && !xff.isBlank()) {
                String[] p = xff.split(",");
                return p[p.length - 1].trim();
            }
            return req.getRemoteAddr();
        }
        return "inconnue";
    }
}
