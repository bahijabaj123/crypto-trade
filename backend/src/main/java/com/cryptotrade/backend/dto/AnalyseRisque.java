package com.cryptotrade.backend.dto;

import java.util.List;

/**
 * Indicateurs de PERFORMANCE et de RISQUE du portefeuille.
 * Inclut la gestion de risque multi-secteurs (cahier des charges §3.2).
 * Les champs Double peuvent etre null quand l'historique des prix est indisponible.
 */
public record AnalyseRisque<ExpositionSecteur>(
  // --- Champs existants ---
  double valeurTotale,
  double investiPct,
  double rendementPct,
  Double volatiliteAnnuellePct,
  Double var95Pct,
  Double var95Usdt,
  Double sharpe,
  Double drawdownMaxPct,
  double hhi,
  String diversification,
  double expositionMaxPct,
  String actifPlusExpose,
  List<Exposition> expositions,
  Integer scoreRisque,
  String niveauRisque,
  List<String> explications,
  String suggestion,
  int joursHistorique,

  // --- Nouveaux champs sectoriels ---
  double hhiSectoriel,
  String diversificationSectorielle,          // BONNE / MOYENNE / FAIBLE / AUCUNE
  String secteurPlusExpose,
  double expositionSecteurMaxPct,
  List<ExpositionSecteur> expositionsSectorielles,
  List<CorrelationSecteurs> correlationsSecteurs,
  List<ContributionRisque> contributionsRisque,
  double ratioDiversification,                // 0 = aucune, 1 = parfaite
  List<String> messagesSecteurs
) {

  /** Part d'un actif dans la valeur totale du portefeuille. */
  public record Exposition(String symbole, double valeur, double poidsPct) {
  }
}
