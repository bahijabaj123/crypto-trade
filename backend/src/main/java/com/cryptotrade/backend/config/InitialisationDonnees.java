package com.cryptotrade.backend.config;

import com.cryptotrade.backend.repository.PortefeuilleRepository;
import com.cryptotrade.backend.service.PortefeuilleService;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

@Component
public class InitialisationDonnees implements ApplicationRunner {

  private final PortefeuilleService portefeuilleService;
  private final PortefeuilleRepository portefeuilleRepository;
  private final UtilisateurCourant utilisateur;

  public InitialisationDonnees(PortefeuilleService portefeuilleService,
                               PortefeuilleRepository portefeuilleRepository,
                               UtilisateurCourant utilisateur) {
    this.portefeuilleService = portefeuilleService;
    this.portefeuilleRepository = portefeuilleRepository;
    this.utilisateur = utilisateur;
  }

  @Override
  public void run(ApplicationArguments args) {
    Long userId = utilisateur.id();
    // Vérifier si le portefeuille existe déjà avant de le créer
    if (portefeuilleRepository.findByUtilisateurId(userId).isEmpty()) {
      portefeuilleService.getOrCreate(userId);
    }
  }
}
