package com.cryptotrade.backend.web;

import com.cryptotrade.backend.config.UtilisateurCourant;
import com.cryptotrade.backend.service.PortefeuilleService;
import com.cryptotrade.backend.service.RisqueService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * Endpoints dédiés aux stratégies de risque sectoriel :
 *  - optimiseur de portefeuille (Markowitz simplifié)
 *  - détection d'anomalies sectorielles (z-score)
 *  - matrice de corrélations (pour la heatmap)
 */
@RestController
@RequestMapping("/api/portefeuille/strategies")
public class SecteurRisqueController {

  private final RisqueService risqueService;
  private final PortefeuilleService portefeuilleService;
  private final UtilisateurCourant utilisateur;

  public SecteurRisqueController(RisqueService risqueService,
                                 PortefeuilleService portefeuilleService,
                                 UtilisateurCourant utilisateur) {
    this.risqueService = risqueService;
    this.portefeuilleService = portefeuilleService;
    this.utilisateur = utilisateur;
  }

  /** Optimiseur : répartition suggérée par secteur (poids inversement proportionnels à la volatilité). */
  @GetMapping("/optimiseur")
  public List<Map<String, Object>> optimiseur() {
    return risqueService.suggererRepartition(
      portefeuilleService.getOrCreate(utilisateur.id()));
  }

  /** Détection d'anomalies : secteurs dont la volatilité récente s'écarte de l'historique. */
  @GetMapping("/anomalies")
  public List<Map<String, Object>> anomalies() {
    return risqueService.detecterAnomalies(
      portefeuilleService.getOrCreate(utilisateur.id()));
  }

  /** Matrice de corrélation entre secteurs (heatmap). */
  @GetMapping("/matrice-correlations")
  public Map<String, Object> matriceCorrelations() {
    return risqueService.matriceCorrelations(
      portefeuilleService.getOrCreate(utilisateur.id()));
  }
}
