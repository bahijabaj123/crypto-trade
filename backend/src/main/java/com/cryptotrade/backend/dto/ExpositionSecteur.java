package com.cryptotrade.backend.dto;

/** Exposition d'un secteur : valeur en USDT et poids en % du portefeuille. */
public record ExpositionSecteur(String secteur, double valeurUsdt, double poidsPct) {}
