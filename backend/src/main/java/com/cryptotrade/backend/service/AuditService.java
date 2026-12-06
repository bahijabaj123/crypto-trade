package com.cryptotrade.backend.service;

import com.cryptotrade.backend.dto.JournalVue;
import com.cryptotrade.backend.model.JournalAudit;
import com.cryptotrade.backend.repository.JournalAuditRepository;
import com.cryptotrade.backend.security.AuthContext;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Tracabilite : enregistre les operations importantes (qui, quoi, quand) dans une CHAINE DE HACHAGE.
 *
 *   empreinte(n) = SHA-256( seq | date | acteur | action | details | empreinte(n-1) )
 *
 * Les ecritures passent par UN SEUL thread, dans leur propre transaction :
 *  - l'ordre de la chaine est garanti ;
 *  - une requete qui echoue (ex. mauvais mot de passe) garde quand meme sa ligne de journal
 *    (avant, la ligne etait annulee avec la transaction de la requete) ;
 *  - les joueurs ne sont jamais ralentis par la base ; une panne du journal n'arrete jamais le jeu.
 */
@Service
public class AuditService {

    private static final Logger LOG = LoggerFactory.getLogger(AuditService.class);
    static final String GENESE = "0".repeat(64);
    private static final int LOT = 500;
    private static final DateTimeFormatter FORMAT_DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss");

    private final JournalAuditRepository repository;
    private final ExecutorService fil = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "audit-writer");
        t.setDaemon(true);
        return t;
    });

    public AuditService(JournalAuditRepository repository) {
        this.repository = repository;
    }

    /** Resultat d'une verification de la chaine. */
    public record Verification(boolean ok, long total, Long premiereAnomalie, String raison,
                               String empreinteTete, long verifieLe) { }

    // ------------------------------------------------------------------ ecriture

    /** Enregistre une action faite par la personne connectee. */
    public void enregistrer(String action, String details) {
        enregistrerPar(AuthContext.emailCourant(), action, details);   // l'email est lu ICI, sur le thread de la requete
    }

    public void enregistrerPar(String acteur, String action, String details) {
        final LocalDateTime date = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
        final String a = nettoyer(acteur, 120, "inconnu");
        final String act = nettoyer(action, 40, "ACTION");
        final String d = nettoyer(details, 500, "");
        try {
            fil.execute(() -> {
                try { ajouter(date, a, act, d); }
                catch (Exception e) { LOG.error("Journal d'audit : ecriture impossible ({})", e.toString()); }
            });
        } catch (Exception e) {
            LOG.error("Journal d'audit : file d'ecriture indisponible ({})", e.toString());
        }
    }

    private void ajouter(LocalDateTime date, String acteur, String action, String details) {
        JournalAudit der = repository.findTopBySeqIsNotNullOrderBySeqDesc();
        long seq = der == null ? 1 : der.getSeq() + 1;
        String prev = der == null ? GENESE : der.getEmpreinte();
        JournalAudit ligne = new JournalAudit();
        ligne.setDate(date);
        ligne.setActeur(acteur);
        ligne.setAction(action);
        ligne.setDetails(details);
        ligne.setSeq(seq);
        ligne.setEmpreintePrecedente(prev);
        ligne.setEmpreinte(empreinte(seq, date, acteur, action, details, prev));
        repository.save(ligne);
    }

    // ------------------------------------------------------------------ lecture

    public List<JournalVue> derniers(int limite) {
        attendreEcritures();
        int taille = Math.max(1, Math.min(limite, 500));
        return repository.findAllByOrderByDateDescIdDesc(PageRequest.of(0, taille)).stream()
                .map(j -> new JournalVue(j.getId(), j.getDate(), j.getActeur(), j.getAction(), j.getDetails()))
                .toList();
    }

    /** Dernieres lignes de la chaine (la plus recente en premier). */
    public List<JournalAudit> dernieresChainees(int limite) {
        attendreEcritures();
        return repository.findBySeqIsNotNullOrderBySeqDesc(PageRequest.of(0, Math.max(1, Math.min(limite, 500))));
    }

    // ------------------------------------------------------------- verification

    /** Recalcule toute la chaine et signale la PREMIERE anomalie. */
    public Verification verifier() {
        attendreEcritures();
        long total = 0;
        long attendu = 1;
        String prev = GENESE;
        long curseur = 0;

        while (true) {
            List<JournalAudit> lot = repository.findBySeqGreaterThanOrderBySeqAsc(curseur, PageRequest.of(0, LOT));
            if (lot.isEmpty()) break;
            for (JournalAudit l : lot) {
                long seq = l.getSeq();
                if (seq != attendu)
                    return anomalie(total, attendu, "ligne manquante (la ligne " + attendu + " a ete supprimee)", prev);
                String recalcule = empreinte(seq, l.getDate().truncatedTo(ChronoUnit.SECONDS), l.getActeur(),
                        l.getAction(), l.getDetails() == null ? "" : l.getDetails(), l.getEmpreintePrecedente());
                if (!recalcule.equals(l.getEmpreinte()))
                    return anomalie(total, seq, "contenu modifie (l'empreinte ne correspond plus)", prev);
                if (!l.getEmpreintePrecedente().equals(prev))
                    return anomalie(total, seq, "chaine rompue (le lien avec la ligne precedente est faux)", prev);
                prev = l.getEmpreinte();
                attendu++;
                total++;
                curseur = seq;
            }
        }
        return new Verification(true, total, null, "Integrite OK", prev, System.currentTimeMillis());
    }

    private Verification anomalie(long total, long seq, String raison, String prev) {
        return new Verification(false, total, seq, raison, prev, System.currentTimeMillis());
    }

    // -------------------------------------------------------------- demonstration

    /** Demo : modifie une ligne comme un pirate (sans recalculer l'empreinte). */
    public int alterer(long seq, String nouveauDetail) {
        attendreEcritures();
        return repository.alterer(seq, nettoyer(nouveauDetail, 500, ""));
    }

    /** Demo : vide la chaine et en demarre une neuve. */
    public void reinitialiser() {
        try {
            fil.submit(repository::supprimerChaine).get(10, TimeUnit.SECONDS);
        } catch (Exception e) {
            LOG.warn("Journal d'audit : reinitialisation impossible ({})", e.toString());
        }
    }

    // ------------------------------------------------------------------ utilitaires

    private void attendreEcritures() {
        try { fil.submit(() -> { }).get(5, TimeUnit.SECONDS); }
        catch (Exception ignore) { /* on lit quand meme ce qui est en base */ }
    }

    /** Pas de retour a la ligne dans les champs : le separateur du hachage est sans ambiguite. */
    static String nettoyer(String s, int max, String defaut) {
        if (s == null || s.isBlank()) return defaut;
        String t = s.replace('\r', ' ').replace('\n', ' ').trim();
        return t.length() > max ? t.substring(0, max) : t;
    }

    static String empreinte(long seq, LocalDateTime date, String acteur, String action, String details, String prev) {
        String brut = seq + "\n" + date.format(FORMAT_DATE) + "\n" + acteur + "\n" + action + "\n" + details + "\n" + prev;
        try {
            byte[] h = MessageDigest.getInstance("SHA-256").digest(brut.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(h);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @PreDestroy
    void arreter() {
        fil.shutdown();
        try { fil.awaitTermination(5, TimeUnit.SECONDS); } catch (InterruptedException ignore) { Thread.currentThread().interrupt(); }
    }
}
