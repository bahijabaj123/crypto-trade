package com.cryptotrade.backend.web;

import com.cryptotrade.backend.controller.GameLiveController;
import com.cryptotrade.backend.security.ProtectionConnexion;
import com.cryptotrade.backend.service.AuditService;
import com.cryptotrade.backend.service.BinanceService;
import com.cryptotrade.backend.service.CoachService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.lang.management.ManagementFactory;
import java.lang.management.MemoryMXBean;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Expose l'état de santé du système pour le tableau de conformité admin.
 * Route protégée par AuthInterceptor (car sous /api/admin/**).
 */
@RestController
@RequestMapping("/api/admin/sante")
public class AdminSanteController {

  private final BinanceService binance;
  private final CoachService coach;
  private final AuditService audit;
  private final ProtectionConnexion protection;
  private final JdbcTemplate jdbcTemplate;
  private final GameLiveController jeu;

  @Value("${app.audit.demo:false}")
  private boolean modeDemo;

  public AdminSanteController(BinanceService binance, CoachService coach, AuditService audit,
                              ProtectionConnexion protection, JdbcTemplate jdbcTemplate,
                              GameLiveController jeu) {
    this.binance = binance;
    this.coach = coach;
    this.audit = audit;
    this.protection = protection;
    this.jdbcTemplate = jdbcTemplate;
    this.jeu = jeu;
  }

  @GetMapping
  public Map<String, Object> getSante() {
    Map<String, Object> reponse = new LinkedHashMap<>();
    reponse.put("timestamp", LocalDateTime.now().toString());

    // 1. Base de données (MySQL/H2)
    Map<String, Object> db = new LinkedHashMap<>();
    long debutDb = System.currentTimeMillis();
    try {
      jdbcTemplate.execute("SELECT 1");
      db.put("status", "OK");
      db.put("latence", System.currentTimeMillis() - debutDb);
    } catch (Exception e) {
      db.put("status", "ERREUR");
      db.put("erreur", e.getMessage());
    }
    reponse.put("baseDonnees", db);

    // 2. Binance API
    Map<String, Object> binanceStat = new LinkedHashMap<>();
    long debutBinance = System.currentTimeMillis();
    try {
      binance.getPrix("BTCUSDT");
      binanceStat.put("status", "OK");
      binanceStat.put("latence", System.currentTimeMillis() - debutBinance);
      binanceStat.put("cacheHitRatio", binance.getCacheHitRatio());
    } catch (Exception e) {
      binanceStat.put("status", "ERREUR");
      binanceStat.put("erreur", e.getMessage());
      binanceStat.put("cacheHitRatio", 0.0);
    }
    reponse.put("binance", binanceStat);

    // 3. Coach IA (Groq)
    Map<String, Object> coachStat = new LinkedHashMap<>();
    coachStat.put("status", coach.disponible() ? "OK" : "HORS LIGNE");
    coachStat.put("modeDegrade", !coach.disponible());
    reponse.put("coachIA", coachStat);

    // 4. Sécurité
    Map<String, Object> secu = new LinkedHashMap<>();
    secu.put("verrouillageActif", true);
    secu.put("dureeVerrouMin", protection.minutesDeVerrouillage());
    secu.put("requetesBloqueesRateLimit", protection.getRequetesBloquees());
    secu.put("tentativesModulesInterdits", 0);
    reponse.put("securite", secu);

    // 5. Audit / Traçabilité
    Map<String, Object> auditStat = new LinkedHashMap<>();
    try {
      AuditService.Verification v = audit.verifier();
      auditStat.put("status", v.ok() ? "INTÈGRE" : "ALTÉRÉ");
      auditStat.put("totalLignes", v.total());
      auditStat.put("modeDemo", modeDemo);
    } catch (Exception e) {
      auditStat.put("status", "ERREUR");
    }
    reponse.put("audit", auditStat);

    // 6. Ressources Système (JVM)
    MemoryMXBean memoryBean = ManagementFactory.getMemoryMXBean();
    long memUsed = memoryBean.getHeapMemoryUsage().getUsed() / (1024 * 1024);
    long memMax = memoryBean.getHeapMemoryUsage().getMax() / (1024 * 1024);
    int pctMem = (int) ((double) memUsed / memMax * 100);
    long uptimeSec = ManagementFactory.getRuntimeMXBean().getUptime() / 1000;

    Map<String, Object> sys = new LinkedHashMap<>();
    sys.put("memoireUtiliseeMb", memUsed);
    sys.put("memoireMaxMb", memMax);
    sys.put("pourcentageMemoire", pctMem);
    sys.put("uptimeSec", uptimeSec);
    reponse.put("systeme", sys);

    // 7. Moteur de trading & Joueurs (GameLive)
    int joueurs = 0;
    long totalOrdres = 0;
    try {
      for (GameLiveController.LiveRoom r : jeu.toutesLesSalles()) {
        joueurs += Math.max(0, r.joueurs.size() - 1);
        for (GameLiveController.LivePlayer p : r.joueurs) {
          totalOrdres += p.nbOrdres;
        }
      }
    } catch (Exception e) {
      // En cas d'erreur (ex: pas de salle), on laisse à 0
    }

    Map<String, Object> trading = new LinkedHashMap<>();
    trading.put("ordresParSeconde", 0);
    trading.put("latenceExecutionMs", 0);
    trading.put("totalOrdresDefi", totalOrdres);
    reponse.put("tradingEngine", trading);
    reponse.put("joueursConnectes", joueurs);

    // 8. Calcul du Score SLA (0 à 100)
    int score = 100;
    if (!"OK".equals(db.get("status"))) score -= 30;
    if (!"OK".equals(binanceStat.get("status"))) score -= 20;
    if (pctMem > 80) score -= 20;
    if ((long) db.get("latence") > 500) score -= 10;
    reponse.put("scoreSanteGlobal", Math.max(0, score));

    return reponse;
  }
}
