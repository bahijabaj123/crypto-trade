package com.cryptotrade.backend.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * Empreinte des mots de passe avec PBKDF2-HMAC-SHA256 (norme NIST, fournie par Java, aucune librairie a ajouter).
 * Format stocke : iterations:sel:empreinte (sel et empreinte en Base64).
 * Le nombre d'iterations est dans l'empreinte : on peut l'augmenter plus tard, et les anciens comptes sont
 * re-hashes automatiquement a leur prochaine connexion (migration transparente).
 */
@Service
public class MotDePasseService {

    private static final int LONGUEUR_BITS = 256;
    private final SecureRandom hasard = new SecureRandom();
    private final int iterations;

    public MotDePasseService(@Value("${app.security.pbkdf2-iterations:310000}") int iterations) {
        this.iterations = Math.max(10_000, iterations);
    }

    public String hasher(String motDePasse) {
        byte[] sel = new byte[16];
        hasard.nextBytes(sel);
        byte[] hash = calculer(motDePasse, sel, iterations);
        Base64.Encoder b64 = Base64.getEncoder();
        return iterations + ":" + b64.encodeToString(sel) + ":" + b64.encodeToString(hash);
    }

    public boolean verifier(String motDePasse, String stocke) {
        try {
            String[] p = stocke.split(":");
            int iter = Integer.parseInt(p[0]);
            byte[] sel = Base64.getDecoder().decode(p[1]);
            byte[] attendu = Base64.getDecoder().decode(p[2]);
            return MessageDigest.isEqual(attendu, calculer(motDePasse, sel, iter));
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** Vrai si l'empreinte stockee utilise moins d'iterations que le reglage actuel. */
    public boolean doitEtreRehache(String stocke) {
        try {
            return Integer.parseInt(stocke.split(":")[0]) < iterations;
        } catch (RuntimeException e) {
            return true;
        }
    }

    private byte[] calculer(String motDePasse, byte[] sel, int iter) {
        try {
            PBEKeySpec spec = new PBEKeySpec(motDePasse.toCharArray(), sel, iter, LONGUEUR_BITS);
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("PBKDF2 indisponible", e);
        }
    }
}
