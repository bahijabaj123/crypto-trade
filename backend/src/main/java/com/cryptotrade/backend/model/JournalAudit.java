package com.cryptotrade.backend.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

/**
 * Une ligne du journal : qui a fait quoi et quand (tracabilite des operations importantes).
 * Chaque nouvelle ligne est liee a la precedente par une empreinte SHA-256 (chaine de hachage) :
 * modifier ou supprimer une ligne casse la chaine. Les anciennes lignes (sans seq) sont ignorees par la verification.
 */
@Entity
@Table(name = "journal_audit")
public class JournalAudit {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private LocalDateTime date = LocalDateTime.now();

    /** Email de la personne (ou "systeme"). */
    @Column(nullable = false, length = 120)
    private String acteur;

    /** Ex. CONNEXION, SCENARIO_CREE, ROLE_MODIFIE... */
    @Column(nullable = false, length = 40)
    private String action;

    @Column(nullable = false, length = 500)
    private String details;

    /** Numero dans la chaine : 1, 2, 3... sans trou (vide pour les anciennes lignes). */
    @Column(unique = true)
    private Long seq;

    @Column(name = "empreinte_precedente", length = 64)
    private String empreintePrecedente;

    @Column(length = 64)
    private String empreinte;

    public Long getId() { return id; }
    public LocalDateTime getDate() { return date; }
    public void setDate(LocalDateTime date) { this.date = date; }
    public String getActeur() { return acteur; }
    public void setActeur(String acteur) { this.acteur = acteur; }
    public String getAction() { return action; }
    public void setAction(String action) { this.action = action; }
    public String getDetails() { return details; }
    public void setDetails(String details) { this.details = details; }
    public Long getSeq() { return seq; }
    public void setSeq(Long seq) { this.seq = seq; }
    public String getEmpreintePrecedente() { return empreintePrecedente; }
    public void setEmpreintePrecedente(String empreintePrecedente) { this.empreintePrecedente = empreintePrecedente; }
    public String getEmpreinte() { return empreinte; }
    public void setEmpreinte(String empreinte) { this.empreinte = empreinte; }
}
