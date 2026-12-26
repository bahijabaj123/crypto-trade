package com.cryptotrade.backend.dto;

/** Contribution d'un secteur à la VaR totale du portefeuille. */
public record ContributionRisque(String secteur, double poidsPct, double contributionVarPct) {}
