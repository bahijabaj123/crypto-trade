package com.cryptotrade.backend.config;

import com.cryptotrade.backend.service.AuthService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Au premier demarrage, cree le compte administrateur initial.
 * Email et mot de passe modifiables dans application.properties :
 *   app.admin.email=...      app.admin.mot-de-passe=...
 * En ligne (profil prod), ils viennent des variables Render ADMIN_EMAIL et ADMIN_PASSWORD (sans valeur par defaut).
 */
@Component
public class InitialisationAdmin implements ApplicationRunner {

    private static final Logger LOG = LoggerFactory.getLogger(InitialisationAdmin.class);
    private static final String MDP_PAR_DEFAUT = "Admin123!";

    private final AuthService auth;
    private final String email;
    private final String motDePasse;

    public InitialisationAdmin(AuthService auth,
                               @Value("${app.admin.email:admin@cryptotrade.local}") String email,
                               @Value("${app.admin.mot-de-passe:Admin123!}") String motDePasse) {
        this.auth = auth;
        this.email = email;
        this.motDePasse = motDePasse;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (MDP_PAR_DEFAUT.equals(motDePasse)) {
            LOG.warn("ATTENTION : le mot de passe administrateur par defaut est utilise. Definissez app.admin.mot-de-passe avant toute mise en ligne.");
        }
        auth.creerAdminParDefaut(email, motDePasse);
    }
}
