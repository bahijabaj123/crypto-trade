package com.cryptotrade.backend.security;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.LongSupplier;

/**
 * Protection contre les attaques par essais repetes (force brute) :
 *  1) verrouillage d'un email apres N echecs dans la fenetre (par defaut 5 echecs en 15 min -> bloque 10 min) ;
 *  2) limitation de debit par adresse IP (par defaut 60 tentatives de connexion/inscription par minute).
 * Tout est en memoire : aucune table, aucune librairie.
 */
@Service
public class ProtectionConnexion {

    private static final int MAX_ENTREES = 10_000;

    private static final class EtatCompte { int echecs; long debutFenetre; long verrouJusqua; }
    private static final class EtatIp { long debut; int compteur; }

    private final int maxEchecs;
    private final long fenetreMs;
    private final long verrouMs;
    private final int maxParMinuteIp;
    private final LongSupplier horloge;

    private final Map<String, EtatCompte> comptes = new HashMap<>();
    private final Map<String, EtatIp> ips = new HashMap<>();

    // 👇 Compteur global des requêtes bloquées (spams/rate-limit)
    private final AtomicLong requetesBloquees = new AtomicLong(0);

    @Autowired
    public ProtectionConnexion(
            @Value("${app.security.max-echecs-connexion:5}") int maxEchecs,
            @Value("${app.security.fenetre-echecs-minutes:15}") long fenetreMinutes,
            @Value("${app.security.verrouillage-minutes:10}") long verrouMinutes,
            @Value("${app.security.max-requetes-auth-par-minute:60}") int maxParMinuteIp) {
        this(maxEchecs, fenetreMinutes * 60_000, verrouMinutes * 60_000, maxParMinuteIp, System::currentTimeMillis);
    }

    ProtectionConnexion(int maxEchecs, long fenetreMs, long verrouMs, int maxParMinuteIp, LongSupplier horloge) {
        this.maxEchecs = maxEchecs;
        this.fenetreMs = fenetreMs;
        this.verrouMs = verrouMs;
        this.maxParMinuteIp = maxParMinuteIp;
        this.horloge = horloge;
    }

    /** A appeler AVANT de verifier le mot de passe. Leve une erreur 429 si l'IP ou le compte est bloque. */
    public synchronized void verifierAutorise(String email, String ip) {
        limiterIp(ip);
        if (email == null || email.isBlank()) return;
        long now = horloge.getAsLong();
        EtatCompte e = comptes.get(email);
        if (e != null && e.verrouJusqua > now) {
            requetesBloquees.incrementAndGet(); // 👈
            long minutes = (e.verrouJusqua - now + 59_999) / 60_000;
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                    "Trop de tentatives. Réessayez dans " + minutes + " minute(s).");
        }
    }

    /** Limite le nombre de tentatives par minute pour une adresse IP (connexion et inscription). */
    public synchronized void limiterIp(String ip) {
        long now = horloge.getAsLong();
        nettoyer(now);
        EtatIp s = ips.computeIfAbsent(ip == null ? "?" : ip, k -> new EtatIp());
        if (now - s.debut >= 60_000) { s.debut = now; s.compteur = 0; }
        s.compteur++;
        if (s.compteur > maxParMinuteIp) {
            requetesBloquees.incrementAndGet(); // 👈
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Trop de requêtes. Patientez une minute.");
        }
    }

    /** Un echec de connexion. Renvoie true si CET echec vient de verrouiller le compte. */
    public synchronized boolean enregistrerEchec(String email) {
        if (email == null || email.isBlank()) return false;
        long now = horloge.getAsLong();
        EtatCompte e = comptes.computeIfAbsent(email, k -> new EtatCompte());
        if (e.verrouJusqua > now) return false;
        if (now - e.debutFenetre > fenetreMs) { e.debutFenetre = now; e.echecs = 0; }
        e.echecs++;
        if (e.echecs >= maxEchecs) {
            e.verrouJusqua = now + verrouMs;
            e.echecs = 0;
            return true;
        }
        return false;
    }

    public synchronized void enregistrerSucces(String email) {
        if (email != null) comptes.remove(email);
    }

    public int minutesDeVerrouillage() { return (int) (verrouMs / 60_000); }

    // 👇 Getter pour le dashboard
    public long getRequetesBloquees() { return requetesBloquees.get(); }

    private void nettoyer(long now) {
        if (comptes.size() > MAX_ENTREES)
            comptes.values().removeIf(e -> e.verrouJusqua < now && now - e.debutFenetre > fenetreMs);
        if (ips.size() > MAX_ENTREES)
            ips.values().removeIf(s -> now - s.debut >= 60_000);
    }
}
