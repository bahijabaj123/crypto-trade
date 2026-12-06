package com.cryptotrade.backend.web;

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

  @Value("${app.audit.demo:false}")
  private boolean modeDemo;

  public AdminSanteController(BinanceService binance, CoachService coach, AuditService audit, ProtectionConnexion protection, JdbcTemplate jdbcTemplate) {
    this.binance = binance;
    this.coach = coach;
    this.audit = audit;
    this.protection = protection;
    this.jdbcTemplate = jdbcTemplate;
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
    } catch (Exception e) {
      binanceStat.put("status", "ERREUR");
      binanceStat.put("erreur", e.getMessage());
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
    Map<String, Object> sys = new LinkedHashMap<>();
    sys.put("memoireUtiliseeMb", memUsed);
    sys.put("memoireMaxMb", memMax);
    sys.put("pourcentageMemoire", (int) ((double) memUsed / memMax * 100));
    reponse.put("systeme", sys);

    return reponse;
  }
}
