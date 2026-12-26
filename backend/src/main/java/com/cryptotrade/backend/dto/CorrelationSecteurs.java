package com.cryptotrade.backend.dto;

/** Corrélation entre deux secteurs (ρ ∈ [-1, 1]). */
public record CorrelationSecteurs(String secteurA, String secteurB, double correlation) {}
