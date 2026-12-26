package com.cryptotrade.backend.service;

import com.cryptotrade.backend.dto.AnalyseRisque;
import com.cryptotrade.backend.dto.ApercuRisque;
import com.cryptotrade.backend.dto.CorrelationSecteurs;
import com.cryptotrade.backend.dto.ContributionRisque;
import com.cryptotrade.backend.dto.ExpositionSecteur;
import com.cryptotrade.backend.dto.ProjectionRisque;
import com.cryptotrade.backend.dto.ScenarioChoc;
import com.cryptotrade.backend.exception.PrixIndisponibleException;
import com.cryptotrade.backend.exception.RegleMetierException;
import com.cryptotrade.backend.model.Portefeuille;
import com.cryptotrade.backend.model.Position;
import com.cryptotrade.backend.model.SensOrdre;
import com.cryptotrade.backend.model.StatutPosition;
import com.cryptotrade.backend.repository.PositionRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Gestion du risque (cahier des charges, section 3.2) :
 *  1. evaluation du risque AVANT chaque ordre  (apercu / verifierAvantOrdre)
 *  2. indicateurs de performance et de risque  (analyser) : rendement, volatilite, VaR, Sharpe,
 *     drawdown maximal, exposition par actif, indice de concentration HHI
 *  3. simulation de crash                      (simulerChoc)
 *  4. gestion de risque MULTI-SECTEURS         (exposition sectorielle, HHI sectoriel,
 *     correlations entre secteurs, contribution a la VaR, ratio de diversification,
 *     controle avant ordre par secteur)
 *  5. strategies de risque                     (optimiseur Markowitz, detection d'anomalies,
 *     matrice de correlations)
 *
 * Les formules sont volontairement simples et expliquees dans les commentaires.
 */
@Service
public class RisqueService {

  static final int JOURS = 90;
  static final double JOURS_PAR_AN = 365;
  static final double SEUIL_HHI = 10000.0 / 3;
  static final double SEUIL_VAR_PCT = 5.0;

  /** Seuil max par secteur (refus au-dela). */
  static final double SEUIL_SECTEUR_MAX = 40.0;
  /** Seuil d'alerte par secteur. */
  static final double SEUIL_SECTEUR_ALERTE = 25.0;

  private final PositionRepository positionRepository;
  private final BinanceService binanceService;
  private final double expositionMaxPct;
  private final double expositionAlertePct;

  public RisqueService(PositionRepository positionRepository,
                       BinanceService binanceService,
                       @Value("${app.risque.exposition-max-pct:40}") double expositionMaxPct,
                       @Value("${app.risque.exposition-alerte-pct:25}") double expositionAlertePct) {
    this.positionRepository = positionRepository;
    this.binanceService = binanceService;
    this.expositionMaxPct = expositionMaxPct;
    this.expositionAlertePct = expositionAlertePct;
  }

  // ------------------------------------------------------------------ structures internes

  private record Etat(Map<String, Double> valeurs, double cash) {
    double investi() {
      return valeurs.values().stream().mapToDouble(Double::doubleValue).sum();
    }
    double total() { return investi() + cash; }
    double valeur(String symbole) { return valeurs.getOrDefault(symbole, 0.0); }
  }

  private record Mesures(Double volatiliteAnnuellePct, Double varPct, Double sharpe, Double drawdownMaxPct,
                         double hhi, double expositionMaxPct, String actifPlusExpose, double investiPct,
                         int jours) {
  }

  // ------------------------------------------------------------------ 1. avant un ordre

  public void verifierAvantOrdre(Portefeuille portefeuille, String symbole, SensOrdre sens,
                                 BigDecimal quantite, BigDecimal prix) {
    ApercuRisque apercu = apercu(portefeuille, symbole, sens, quantite, prix);
    if (!apercu.autorise()) {
      throw new RegleMetierException(apercu.messages().get(0));
    }
  }

  public ApercuRisque apercu(Portefeuille portefeuille, String symbole, SensOrdre sens,
                             BigDecimal quantite, BigDecimal prix) {
    String s = symbole.trim().toUpperCase(Locale.ROOT);
    double montant = prix.multiply(quantite).doubleValue();

    Etat avant = lireEtat(portefeuille, s, prix);
    Map<String, Double> valeursApres = new LinkedHashMap<>(avant.valeurs());
    double cashApres;
    if (sens == SensOrdre.ACHAT) {
      valeursApres.merge(s, montant, Double::sum);
      cashApres = Math.max(0, avant.cash() - montant);
    } else {
      valeursApres.put(s, Math.max(0, avant.valeur(s) - montant));
      cashApres = avant.cash() + montant;
    }
    Etat apres = new Etat(valeursApres, cashApres);

    Mesures mAvant = mesurer(avant);
    Mesures mApres = mesurer(apres);
    double expAvant = pourcent(avant.valeur(s), avant.total());
    double expApres = pourcent(apres.valeur(s), apres.total());

    List<String> messages = new ArrayList<>();
    boolean refuse = false;
    boolean attention = false;
    Double quantiteMax = null;

    if (sens == SensOrdre.ACHAT) {
      double valeurMax = expositionMaxPct / 100 * avant.total() - avant.valeur(s);
      double qMax = Math.max(0, valeurMax / prix.doubleValue());
      quantiteMax = BigDecimal.valueOf(qMax).setScale(6, RoundingMode.DOWN).doubleValue();

      if (expApres > expositionMaxPct + 1e-9) {
        refuse = true;
        messages.add(String.format(Locale.ROOT,
          "Refusé : cet achat porterait %s à %.1f %% du portefeuille (maximum autorisé : %.0f %%). "
            + "Quantité maximale pour cet actif : %s.",
          court(s), expApres, expositionMaxPct, texte(quantiteMax)));
      } else if (expApres > expositionAlertePct) {
        attention = true;
        messages.add(String.format(Locale.ROOT,
          "Attention : %s représenterait %.1f %% du portefeuille (seuil d'alerte : %.0f %%).",
          court(s), expApres, expositionAlertePct));
      }
    } else {
      messages.add(String.format(Locale.ROOT,
        "Cette vente réduit votre exposition à %s de %.1f %% à %.1f %%.",
        court(s), expAvant, expApres));
    }

    // --- Contrôle sectoriel ---
    Map<SecteurMapping.Secteur, Double> parSecteurApres = expositionParSecteur(apres);
    SecteurMapping.Secteur secOrdre = SecteurMapping.secteurDe(s);
    double expSecteurApres = pourcent(
      parSecteurApres.getOrDefault(secOrdre, 0.0), apres.total());

    if (sens == SensOrdre.ACHAT) {
      if (expSecteurApres > SEUIL_SECTEUR_MAX + 1e-9) {
        refuse = true;
        messages.add(String.format(Locale.ROOT,
          "Refusé : cet achat porterait le secteur %s à %.1f %% du portefeuille "
            + "(maximum %.0f %% par secteur). Diversifiez sur d'autres secteurs.",
          secOrdre.libelle, expSecteurApres, SEUIL_SECTEUR_MAX));
      } else if (expSecteurApres > SEUIL_SECTEUR_ALERTE) {
        attention = true;
        messages.add(String.format(Locale.ROOT,
          "Attention : le secteur %s représenterait %.1f %% du portefeuille "
            + "(seuil d'alerte %.0f %%).",
          secOrdre.libelle, expSecteurApres, SEUIL_SECTEUR_ALERTE));
      }
    }

    // Impact sur la VaR
    Double varUsdtAvant = enUsdt(mAvant.varPct(), avant.total());
    Double varUsdtApres = enUsdt(mApres.varPct(), apres.total());
    if (varUsdtAvant != null && varUsdtApres != null) {
      double diff = varUsdtApres - varUsdtAvant;
      messages.add(String.format(Locale.ROOT,
        "Impact sur la VaR 95 %% (perte probable max. sur 1 jour) : %.0f → %.0f USDT (%s%.0f).",
        varUsdtAvant, varUsdtApres, diff >= 0 ? "+" : "", diff));
      if (sens == SensOrdre.ACHAT && mApres.varPct() > SEUIL_VAR_PCT && mApres.varPct() > mAvant.varPct()) {
        attention = true;
        messages.add(String.format(Locale.ROOT,
          "Attention : après cet ordre, vous pourriez perdre plus de %.0f %% de votre portefeuille en une journée.",
          SEUIL_VAR_PCT));
      }
    }

    // Concentration actif
    if (sens == SensOrdre.ACHAT && mApres.investiPct() >= 20 && mApres.hhi() > SEUIL_HHI
      && mApres.hhi() > mAvant.hhi()) {
      attention = true;
      messages.add(String.format(Locale.ROOT,
        "Attention : portefeuille peu diversifié (HHI = %.0f, équivalent à %.1f actif(s) de même poids).",
        mApres.hhi(), 10000 / mApres.hhi()));
    }

    if (!refuse && !attention && sens == SensOrdre.ACHAT) {
      messages.add(0, "Aucun problème de risque détecté : exposition et diversification restent acceptables.");
    }
    String niveau = refuse ? "REFUSE" : attention ? "ATTENTION" : "OK";

    return new ApercuRisque(!refuse, niveau, messages,
      r2(expAvant), r2(expApres), r2(mAvant.hhi()), r2(mApres.hhi()),
      arrondi(mAvant.varPct()), arrondi(mApres.varPct()),
      arrondi(varUsdtAvant), arrondi(varUsdtApres), quantiteMax);
  }

  // ------------------------------------------------------------------ 2. indicateurs du portefeuille

  public AnalyseRisque analyser(Portefeuille portefeuille) {
    Etat etat = lireEtat(portefeuille, null, null);
    Mesures m = mesurer(etat);
    double total = etat.total();
    double rendement = portefeuille.getSoldeInitial().signum() == 0 ? 0
      : (total - portefeuille.getSoldeInitial().doubleValue())
      / portefeuille.getSoldeInitial().doubleValue() * 100;

    List<AnalyseRisque.Exposition> expositions = etat.valeurs().entrySet().stream()
      .filter(e -> e.getValue() > 0)
      .sorted(Map.Entry.<String, Double>comparingByValue().reversed())
      .map(e -> new AnalyseRisque.Exposition(e.getKey(), r2(e.getValue()), r2(pourcent(e.getValue(), total))))
      .toList();

    String diversification = etat.investi() <= 0 ? "AUCUNE"
      : m.hhi() <= 2000 ? "BONNE" : m.hhi() <= SEUIL_HHI ? "MOYENNE" : "FAIBLE";

    // --- score de risque 0-100 + explication
    List<String> explications = new ArrayList<>();
    Integer score = null;
    String niveau = "INDISPONIBLE";
    if (m.volatiliteAnnuellePct() != null && m.varPct() != null) {
      double ptsVol = 40 * Math.min(m.volatiliteAnnuellePct() / 80, 1);
      double ptsVar = 30 * Math.min(m.varPct() / 8, 1);
      double ptsExp = 30 * Math.min(m.expositionMaxPct() / 60, 1);
      score = (int) Math.round(ptsVol + ptsVar + ptsExp);
      niveau = score < 33 ? "FAIBLE" : score < 66 ? "MODERE" : "ELEVE";
      explications.add(String.format(Locale.ROOT,
        "Volatilité : le portefeuille varie de %.0f %% par an → %.0f/40 points.",
        m.volatiliteAnnuellePct(), ptsVol));
      explications.add(String.format(Locale.ROOT,
        "VaR : sur une journée, la perte probable maximale est de %.1f %% (≈ %.0f USDT) → %.0f/30 points.",
        m.varPct(), m.varPct() / 100 * total, ptsVar));
      explications.add(String.format(Locale.ROOT,
        "Exposition : %s pèse %.0f %% du portefeuille → %.0f/30 points.",
        m.actifPlusExpose() == null ? "aucun actif" : court(m.actifPlusExpose()),
        m.expositionMaxPct(), ptsExp));
    } else if (etat.investi() > 0) {
      explications.add("L'historique des prix est indisponible : volatilité, VaR, Sharpe et drawdown "
        + "ne peuvent pas être calculés pour le moment.");
    }
    if (etat.investi() > 0) {
      explications.add(String.format(Locale.ROOT,
        "Diversification : HHI = %.0f, comme si vous déteniez %.1f actif(s) de même poids.",
        m.hhi(), 10000 / m.hhi()));
    }
    explications.add(String.format(Locale.ROOT,
      "%.0f %% du portefeuille est en cash (USDT), donc sans risque de marché.", 100 - m.investiPct()));

    // --- conseil de reequilibrage
    String suggestion = null;
    if (m.actifPlusExpose() != null && m.expositionMaxPct() > expositionAlertePct) {
      double excedent = (m.expositionMaxPct() - expositionAlertePct) / 100 * total;
      suggestion = String.format(Locale.ROOT,
        "%s pèse %.0f %% du portefeuille. Vendre environ %.0f USDT de %s (ou répartir sur d'autres cryptos) "
          + "le ramènerait sous le seuil d'alerte de %.0f %%.",
        court(m.actifPlusExpose()), m.expositionMaxPct(), excedent, court(m.actifPlusExpose()),
        expositionAlertePct);
    } else if (etat.investi() > 0 && m.hhi() > SEUIL_HHI && m.investiPct() >= 20) {
      suggestion = "Votre portefeuille est concentré sur peu d'actifs : ajouter d'autres cryptos "
        + "réduirait le risque spécifique à chacune.";
    }

    // --- Calculs sectoriels ---
    Map<SecteurMapping.Secteur, Double> parSecteur = expositionParSecteur(etat);
    double hhiSec = hhiSectoriel(parSecteur, etat.investi());
    String divSec = etat.investi() <= 0 ? "AUCUNE"
      : hhiSec <= 2000 ? "BONNE"
      : hhiSec <= SEUIL_HHI ? "MOYENNE" : "FAIBLE";
    Map.Entry<SecteurMapping.Secteur, Double> topSec = parSecteur.entrySet().stream()
      .max(Map.Entry.comparingByValue()).orElse(null);
    String secteurMax = topSec == null ? null : topSec.getKey().libelle;
    double expSecMax = topSec == null ? 0 : pourcent(topSec.getValue(), total);
    List<ExpositionSecteur> expSec = expositionsSectorielles(parSecteur, total);
    List<CorrelationSecteurs> corrs = correlationsSecteurs(etat);
    List<ContributionRisque> contribs = contributionsRisque(etat);
    double ratioDiv = ratioDiversification(etat);
    List<String> msgsSec = messagesSecteurs(parSecteur, total);

    return new AnalyseRisque(
      r2(total), r2(m.investiPct()), r2(rendement),
      arrondi(m.volatiliteAnnuellePct()), arrondi(m.varPct()), arrondi(enUsdt(m.varPct(), total)),
      arrondi(m.sharpe()), arrondi(m.drawdownMaxPct()), r2(m.hhi()), diversification,
      r2(m.expositionMaxPct()), m.actifPlusExpose(), expositions,
      score, niveau, explications, suggestion, m.jours(),
      // --- Nouveaux champs sectoriels ---
      r2(hhiSec), divSec, secteurMax, r2(expSecMax),
      expSec, corrs, contribs, r2(ratioDiv), msgsSec
    );
  }

  // ------------------------------------------------------------------ 3. simulation de crash

  public ScenarioChoc simulerChoc(Portefeuille portefeuille, double chocPct) {
    double choc = Math.max(0, Math.min(100, chocPct));
    Etat etat = lireEtat(portefeuille, null, null);
    double total = etat.total();
    List<ScenarioChoc.Ligne> lignes = etat.valeurs().entrySet().stream()
      .filter(e -> e.getValue() > 0)
      .map(e -> new ScenarioChoc.Ligne(e.getKey(), r2(e.getValue() * choc / 100)))
      .sorted(Comparator.comparingDouble(ScenarioChoc.Ligne::perteUsdt).reversed())
      .toList();
    double perte = etat.investi() * choc / 100;
    return new ScenarioChoc(choc, r2(total), r2(perte), r2(total - perte),
      total == 0 ? 0 : r2(perte / total * 100), lignes);
  }

  // ------------------------------------------------------------------ calculs de base

  private Etat lireEtat(Portefeuille p, String symboleConnu, BigDecimal prixConnu) {
    Map<String, Double> valeurs = new LinkedHashMap<>();
    List<Position> positions = positionRepository
      .findByPortefeuilleIdAndStatutOrderByDateOuvertureDesc(p.getId(), StatutPosition.OUVERTE);
    for (Position pos : positions) {
      BigDecimal prix;
      if (pos.getSymbole().equals(symboleConnu) && prixConnu != null) {
        prix = prixConnu;
      } else {
        try {
          prix = binanceService.getPrix(pos.getSymbole());
        } catch (PrixIndisponibleException | RegleMetierException e) {
          prix = pos.getPrixMoyenAchat();
        }
      }
      valeurs.merge(pos.getSymbole(), prix.multiply(pos.getQuantite()).doubleValue(), Double::sum);
    }
    return new Etat(valeurs, p.getSoldeDisponible().doubleValue());
  }

  private Mesures mesurer(Etat etat) {
    double total = etat.total();
    double investi = etat.investi();
    double investiPct = pourcent(investi, total);

    double hhi = 0;
    String actifMax = null;
    double expMax = 0;
    for (Map.Entry<String, Double> e : etat.valeurs().entrySet()) {
      if (e.getValue() <= 0) continue;
      double w = e.getValue() / investi;
      hhi += w * w;
      double exp = pourcent(e.getValue(), total);
      if (exp > expMax) { expMax = exp; actifMax = e.getKey(); }
    }
    hhi *= 10000;

    if (total <= 0) return new Mesures(null, null, null, null, hhi, expMax, actifMax, investiPct, 0);
    if (investi <= 0) return new Mesures(0.0, 0.0, null, 0.0, 0, 0, null, 0, 0);

    double[] r = rendementsPortefeuille(etat);
    if (r == null) return new Mesures(null, null, null, null, hhi, expMax, actifMax, investiPct, 0);
    int n = r.length;

    double moyenne = Arrays.stream(r).average().orElse(0);
    double variance = n > 1 ? Arrays.stream(r).map(x -> (x - moyenne) * (x - moyenne)).sum() / (n - 1) : 0;
    double ecartType = Math.sqrt(variance);
    double volAnnuelle = ecartType * Math.sqrt(JOURS_PAR_AN) * 100;

    double[] tries = r.clone();
    Arrays.sort(tries);
    double percentile5 = tries[(int) Math.floor(0.05 * n)];
    double varPct = Math.max(0, -percentile5) * 100;

    Double sharpe = ecartType > 0 ? moyenne / ecartType * Math.sqrt(JOURS_PAR_AN) : null;

    double valeur = 1, sommet = 1, ddMax = 0;
    for (double x : r) {
      valeur *= 1 + x;
      sommet = Math.max(sommet, valeur);
      ddMax = Math.max(ddMax, (sommet - valeur) / sommet);
    }

    return new Mesures(volAnnuelle, varPct, sharpe, ddMax * 100, hhi, expMax, actifMax, investiPct, n);
  }

  private double[] rendementsPortefeuille(Etat etat) {
    double total = etat.total();
    Map<String, List<Double>> cours = new LinkedHashMap<>();
    int n = Integer.MAX_VALUE;
    for (Map.Entry<String, Double> e : etat.valeurs().entrySet()) {
      if (e.getValue() <= 0) continue;
      List<Double> serie = binanceService.getCloturesJournalieres(e.getKey(), JOURS);
      if (serie == null || serie.size() < 11) return null;
      cours.put(e.getKey(), serie);
      n = Math.min(n, serie.size() - 1);
    }
    if (cours.isEmpty()) return null;
    double[] r = new double[n];
    for (Map.Entry<String, List<Double>> e : cours.entrySet()) {
      List<Double> c = e.getValue();
      double poids = etat.valeur(e.getKey()) / total;
      int decalage = c.size() - 1 - n;
      for (int t = 0; t < n; t++) {
        r[t] += poids * (c.get(decalage + t + 1) / c.get(decalage + t) - 1);
      }
    }
    return r;
  }

  // ------------------------------------------------------------------ 4. projection (Monte-Carlo)

  static final int SIMULATIONS = 1000;

  public ProjectionRisque projeter(Portefeuille portefeuille, int jours) {
    int horizon = Math.max(5, Math.min(jours, 90));
    Etat etat = lireEtat(portefeuille, null, null);
    double valeur0 = etat.total();

    if (etat.investi() <= 0) {
      return new ProjectionRisque(false,
        "Votre portefeuille est entièrement en cash (USDT) : sa valeur ne varie pas. "
          + "Achetez des cryptos pour voir une projection.",
        horizon, 0, 0, r2(valeur0), r2(valeur0), r2(valeur0), r2(valeur0), 0, 0, List.of());
    }
    double[] r = rendementsPortefeuille(etat);
    if (r == null || r.length < 10) {
      return new ProjectionRisque(false,
        "L'historique des prix Binance est indisponible pour le moment : la projection ne peut pas être calculée.",
        horizon, 0, 0, r2(valeur0), r2(valeur0), r2(valeur0), r2(valeur0), 0, 0, List.of());
    }

    java.util.Random hasard = new java.util.Random(42);
    double[][] valeurs = new double[horizon + 1][SIMULATIONS];
    for (int sim = 0; sim < SIMULATIONS; sim++) {
      double v = valeur0;
      valeurs[0][sim] = v;
      for (int jour = 1; jour <= horizon; jour++) {
        v *= 1 + r[hasard.nextInt(r.length)];
        valeurs[jour][sim] = v;
      }
    }

    List<ProjectionRisque.Point> trajectoire = new ArrayList<>();
    for (int jour = 0; jour <= horizon; jour++) {
      double[] colonne = valeurs[jour].clone();
      Arrays.sort(colonne);
      trajectoire.add(new ProjectionRisque.Point(jour,
        r2(percentile(colonne, 5)), r2(percentile(colonne, 25)), r2(percentile(colonne, 50)),
        r2(percentile(colonne, 75)), r2(percentile(colonne, 95))));
    }

    double[] finales = valeurs[horizon].clone();
    long enPerte = Arrays.stream(finales).filter(v -> v < valeur0).count();
    long perdent10 = Arrays.stream(finales).filter(v -> v < valeur0 * 0.9).count();
    ProjectionRisque.Point fin = trajectoire.get(horizon);
    double probaPerte = enPerte * 100.0 / SIMULATIONS;
    String message = String.format(Locale.ROOT,
      "Sur %d simulations, votre portefeuille vaudrait entre %.0f USDT (pire cas) et %.0f USDT (meilleur cas) "
        + "dans %d jours, avec %.0f USDT comme cas médian. %.0f %% des simulations finissent en perte. "
        + "Ce n'est pas une prédiction : on suppose que les jours à venir ressemblent aux %d derniers jours.",
      SIMULATIONS, fin.p5(), fin.p95(), horizon, fin.p50(), probaPerte, r.length);

    return new ProjectionRisque(true, message, horizon, SIMULATIONS, r.length, r2(valeur0),
      fin.p5(), fin.p50(), fin.p95(), r2(probaPerte), r2(perdent10 * 100.0 / SIMULATIONS), trajectoire);
  }

  private static double percentile(double[] tries, int p) {
    int index = (int) Math.min(tries.length - 1, Math.floor(p / 100.0 * tries.length));
    return tries[index];
  }

  // ------------------------------------------------------------------ 5. MULTI-SECTEURS

  private Map<SecteurMapping.Secteur, Double> expositionParSecteur(Etat etat) {
    Map<SecteurMapping.Secteur, Double> parSecteur = new LinkedHashMap<>();
    for (Map.Entry<String, Double> e : etat.valeurs().entrySet()) {
      if (e.getValue() <= 0) continue;
      SecteurMapping.Secteur sec = SecteurMapping.secteurDe(e.getKey());
      parSecteur.merge(sec, e.getValue(), Double::sum);
    }
    return parSecteur;
  }

  private double hhiSectoriel(Map<SecteurMapping.Secteur, Double> parSecteur, double investi) {
    if (investi <= 0) return 0;
    double hhi = 0;
    for (double v : parSecteur.values()) {
      double w = v / investi;
      hhi += w * w;
    }
    return hhi * 10000;
  }

  private List<ExpositionSecteur> expositionsSectorielles(
    Map<SecteurMapping.Secteur, Double> parSecteur, double total) {
    return parSecteur.entrySet().stream()
      .filter(e -> e.getValue() > 0)
      .sorted(Map.Entry.<SecteurMapping.Secteur, Double>comparingByValue().reversed())
      .map(e -> new ExpositionSecteur(
        e.getKey().libelle,
        r2(e.getValue()),
        r2(pourcent(e.getValue(), total))))
      .toList();
  }

  private List<CorrelationSecteurs> correlationsSecteurs(Etat etat) {
    Map<SecteurMapping.Secteur, List<String>> actifsParSecteur = new LinkedHashMap<>();
    for (Map.Entry<String, Double> e : etat.valeurs().entrySet()) {
      if (e.getValue() <= 0) continue;
      SecteurMapping.Secteur sec = SecteurMapping.secteurDe(e.getKey());
      actifsParSecteur.computeIfAbsent(sec, k -> new ArrayList<>()).add(e.getKey());
    }
    if (actifsParSecteur.size() < 2) return List.of();

    Map<SecteurMapping.Secteur, double[]> rendementsSecteur = new LinkedHashMap<>();
    int n = Integer.MAX_VALUE;
    for (Map.Entry<SecteurMapping.Secteur, List<String>> e : actifsParSecteur.entrySet()) {
      List<double[]> series = new ArrayList<>();
      for (String symbole : e.getValue()) {
        List<Double> clotures = binanceService.getCloturesJournalieres(symbole, JOURS);
        if (clotures == null || clotures.size() < 11) continue;
        double[] r = new double[clotures.size() - 1];
        for (int i = 0; i < r.length; i++) r[i] = clotures.get(i + 1) / clotures.get(i) - 1;
        series.add(r);
        n = Math.min(n, r.length);
      }
      if (series.isEmpty()) continue;
      double[] moyenne = new double[n];
      for (double[] r : series) {
        int decalage = r.length - n;
        for (int i = 0; i < n; i++) moyenne[i] += r[decalage + i];
      }
      for (int i = 0; i < n; i++) moyenne[i] /= series.size();
      rendementsSecteur.put(e.getKey(), moyenne);
    }
    if (rendementsSecteur.size() < 2) return List.of();

    List<SecteurMapping.Secteur> secteurs = new ArrayList<>(rendementsSecteur.keySet());
    List<CorrelationSecteurs> resultats = new ArrayList<>();
    for (int i = 0; i < secteurs.size(); i++) {
      for (int j = i + 1; j < secteurs.size(); j++) {
        double[] a = rendementsSecteur.get(secteurs.get(i));
        double[] b = rendementsSecteur.get(secteurs.get(j));
        double corr = correlation(a, b);
        if (!Double.isNaN(corr)) {
          resultats.add(new CorrelationSecteurs(
            secteurs.get(i).libelle, secteurs.get(j).libelle, r2(corr)));
        }
      }
    }
    resultats.sort((x, y) -> Double.compare(Math.abs(y.correlation()), Math.abs(x.correlation())));
    return resultats;
  }

  private static double correlation(double[] a, double[] b) {
    int n = Math.min(a.length, b.length);
    if (n < 2) return Double.NaN;
    double moyA = 0, moyB = 0;
    for (int i = 0; i < n; i++) { moyA += a[i]; moyB += b[i]; }
    moyA /= n; moyB /= n;
    double cov = 0, varA = 0, varB = 0;
    for (int i = 0; i < n; i++) {
      cov += (a[i] - moyA) * (b[i] - moyB);
      varA += (a[i] - moyA) * (a[i] - moyA);
      varB += (b[i] - moyB) * (b[i] - moyB);
    }
    if (varA == 0 || varB == 0) return Double.NaN;
    return cov / Math.sqrt(varA * varB);
  }

  private List<ContributionRisque> contributionsRisque(Etat etat) {
    double total = etat.total();
    if (total <= 0 || etat.investi() <= 0) return List.of();
    double[] rPortefeuille = rendementsPortefeuille(etat);
    if (rPortefeuille == null) return List.of();
    int n = rPortefeuille.length;

    Map<SecteurMapping.Secteur, List<String>> actifsParSecteur = new LinkedHashMap<>();
    for (Map.Entry<String, Double> e : etat.valeurs().entrySet()) {
      if (e.getValue() <= 0) continue;
      SecteurMapping.Secteur sec = SecteurMapping.secteurDe(e.getKey());
      actifsParSecteur.computeIfAbsent(sec, k -> new ArrayList<>()).add(e.getKey());
    }

    double varPortefeuille = variance(rPortefeuille);
    if (varPortefeuille <= 0) return List.of();

    List<ContributionRisque> resultats = new ArrayList<>();
    for (Map.Entry<SecteurMapping.Secteur, List<String>> e : actifsParSecteur.entrySet()) {
      double poidsSecteur = pourcent(
        e.getValue().stream().mapToDouble(s -> etat.valeur(s)).sum(), total) / 100.0;
      double[] rSecteur = rendementSecteur(e.getValue(), n);
      if (rSecteur == null) continue;
      double cov = covariance(rSecteur, rPortefeuille);
      double beta = cov / varPortefeuille;
      double contribution = poidsSecteur * beta * 100;
      resultats.add(new ContributionRisque(e.getKey().libelle, r2(poidsSecteur * 100), r2(contribution)));
    }
    resultats.sort((x, y) -> Double.compare(y.contributionVarPct(), x.contributionVarPct()));
    return resultats;
  }

  private double[] rendementSecteur(List<String> symboles, int n) {
    List<double[]> series = new ArrayList<>();
    for (String s : symboles) {
      List<Double> clotures = binanceService.getCloturesJournalieres(s, JOURS);
      if (clotures == null || clotures.size() < 11) continue;
      double[] r = new double[clotures.size() - 1];
      for (int i = 0; i < r.length; i++) r[i] = clotures.get(i + 1) / clotures.get(i) - 1;
      series.add(r);
    }
    if (series.isEmpty()) return null;
    double[] moyenne = new double[n];
    for (double[] r : series) {
      int decalage = r.length - n;
      for (int i = 0; i < n; i++) moyenne[i] += r[decalage + i];
    }
    for (int i = 0; i < n; i++) moyenne[i] /= series.size();
    return moyenne;
  }

  private static double variance(double[] x) {
    double moy = Arrays.stream(x).average().orElse(0);
    double v = 0;
    for (double v2 : x) v += (v2 - moy) * (v2 - moy);
    return x.length > 1 ? v / (x.length - 1) : 0;
  }

  private static double covariance(double[] a, double[] b) {
    int n = Math.min(a.length, b.length);
    double moyA = Arrays.stream(a).limit(n).average().orElse(0);
    double moyB = Arrays.stream(b).limit(n).average().orElse(0);
    double cov = 0;
    for (int i = 0; i < n; i++) cov += (a[i] - moyA) * (b[i] - moyB);
    return n > 1 ? cov / (n - 1) : 0;
  }

  private double ratioDiversification(Etat etat) {
    double total = etat.total();
    if (total <= 0 || etat.investi() <= 0) return 0;
    double[] rPortefeuille = rendementsPortefeuille(etat);
    if (rPortefeuille == null || rPortefeuille.length < 2) return 0;
    double sigmaPortefeuille = Math.sqrt(variance(rPortefeuille));
    if (sigmaPortefeuille <= 0) return 0;

    Map<SecteurMapping.Secteur, List<String>> actifsParSecteur = new LinkedHashMap<>();
    for (Map.Entry<String, Double> e : etat.valeurs().entrySet()) {
      if (e.getValue() <= 0) continue;
      SecteurMapping.Secteur sec = SecteurMapping.secteurDe(e.getKey());
      actifsParSecteur.computeIfAbsent(sec, k -> new ArrayList<>()).add(e.getKey());
    }

    double sommePonderee = 0;
    for (Map.Entry<SecteurMapping.Secteur, List<String>> e : actifsParSecteur.entrySet()) {
      double poids = pourcent(
        e.getValue().stream().mapToDouble(s -> etat.valeur(s)).sum(), total) / 100.0;
      double[] r = rendementSecteur(e.getValue(), rPortefeuille.length);
      if (r == null) continue;
      sommePonderee += poids * Math.sqrt(variance(r));
    }
    return Math.max(0, 1 - sommePonderee / sigmaPortefeuille);
  }

  private List<String> messagesSecteurs(Map<SecteurMapping.Secteur, Double> parSecteur, double total) {
    List<String> messages = new ArrayList<>();
    if (parSecteur.isEmpty()) return messages;
    Map.Entry<SecteurMapping.Secteur, Double> top = parSecteur.entrySet().stream()
      .max(Map.Entry.comparingByValue()).orElse(null);
    if (top == null) return messages;
    double exp = pourcent(top.getValue(), total);
    if (exp > SEUIL_SECTEUR_MAX) {
      messages.add(String.format(Locale.ROOT,
        "⚠️ Le secteur %s pèse %.1f %% du portefeuille (maximum %.0f %% par secteur). "
          + "Diversifiez sur d'autres secteurs.",
        top.getKey().libelle, exp, SEUIL_SECTEUR_MAX));
    } else if (exp > SEUIL_SECTEUR_ALERTE) {
      messages.add(String.format(Locale.ROOT,
        "Attention : le secteur %s pèse %.1f %% du portefeuille (seuil d'alerte %.0f %%).",
        top.getKey().libelle, exp, SEUIL_SECTEUR_ALERTE));
    }
    return messages;
  }

  // ------------------------------------------------------------------ 6. STRATEGIES DE RISQUE

  /**
   * Optimiseur de portefeuille (Markowitz simplifie) :
   * suggere une repartition par secteur qui minimise le risque.
   * Methode : poids inversement proportionnels a la volatilite de chaque secteur.
   */
  public List<Map<String, Object>> suggererRepartition(Portefeuille portefeuille) {
    Etat etat = lireEtat(portefeuille, null, null);
    double total = etat.total();
    if (total <= 0) return List.of();

    Map<SecteurMapping.Secteur, Double> parSecteur = expositionParSecteur(etat);
    if (parSecteur.isEmpty()) return List.of();

    // Volatilite de chaque secteur
    Map<SecteurMapping.Secteur, Double> vols = new LinkedHashMap<>();
    for (Map.Entry<SecteurMapping.Secteur, Double> e : parSecteur.entrySet()) {
      List<String> actifs = etat.valeurs().entrySet().stream()
        .filter(x -> x.getValue() > 0
          && SecteurMapping.secteurDe(x.getKey()) == e.getKey())
        .map(Map.Entry::getKey).toList();
      double[] r = rendementSecteur(actifs, JOURS);
      vols.put(e.getKey(), r == null ? 0.02 : Math.sqrt(variance(r)));
    }

    // Poids optimaux : inversement proportionnels a la volatilite
    double sommeInverse = vols.values().stream()
      .mapToDouble(v -> 1.0 / Math.max(v, 0.001)).sum();

    List<Map<String, Object>> suggestions = new ArrayList<>();
    for (Map.Entry<SecteurMapping.Secteur, Double> e : parSecteur.entrySet()) {
      double poidsActuel = pourcent(e.getValue(), total);
      double poidsOptimal = (1.0 / Math.max(vols.get(e.getKey()), 0.001))
        / sommeInverse * 100;
      double delta = poidsOptimal - poidsActuel;
      String action = delta > 1 ? "AUGMENTER"
        : delta < -1 ? "RÉDUIRE" : "GARDER";

      Map<String, Object> ligne = new LinkedHashMap<>();
      ligne.put("secteur", e.getKey().libelle);
      ligne.put("poidsActuel", r2(poidsActuel));
      ligne.put("poidsOptimal", r2(poidsOptimal));
      ligne.put("delta", r2(delta));
      ligne.put("action", action);
      ligne.put("volatilite", r2(vols.get(e.getKey()) * 100));
      suggestions.add(ligne);
    }
    suggestions.sort((a, b) -> Double.compare(
      Math.abs((double) b.get("delta")),
      Math.abs((double) a.get("delta"))));
    return suggestions;
  }

  /**
   * Detection d'anomalies sectorielles :
   * un secteur dont la volatilite sur les 7 derniers jours s'ecarte de plus
   * de 1.5 ecart-type de sa volatilite historique (90 jours) est signale.
   */
  public List<Map<String, Object>> detecterAnomalies(Portefeuille portefeuille) {
    Etat etat = lireEtat(portefeuille, null, null);
    List<Map<String, Object>> anomalies = new ArrayList<>();
    Map<SecteurMapping.Secteur, Double> parSecteur = expositionParSecteur(etat);

    for (Map.Entry<SecteurMapping.Secteur, Double> e : parSecteur.entrySet()) {
      List<String> actifs = etat.valeurs().entrySet().stream()
        .filter(x -> x.getValue() > 0
          && SecteurMapping.secteurDe(x.getKey()) == e.getKey())
        .map(Map.Entry::getKey).toList();
      double[] r = rendementSecteur(actifs, JOURS);
      if (r == null || r.length < 30) continue;

      double[] recents = Arrays.copyOfRange(r, r.length - 7, r.length);
      double volRecente = Math.sqrt(variance(recents));
      double volHistorique = Math.sqrt(variance(r));
      double zScore = volHistorique > 0
        ? (volRecente - volHistorique) / volHistorique : 0;

      if (Math.abs(zScore) > 1.5) {
        Map<String, Object> a = new LinkedHashMap<>();
        a.put("secteur", e.getKey().libelle);
        a.put("volRecente", r2(volRecente * 100));
        a.put("volHistorique", r2(volHistorique * 100));
        a.put("zScore", r2(zScore));
        a.put("niveau", Math.abs(zScore) > 2 ? "CRITIQUE" : "ATTENTION");
        a.put("message", zScore > 0
          ? "Volatilité anormalement élevée sur les 7 derniers jours"
          : "Volatilité anormalement basse (possible accalmie avant tempête)");
        anomalies.add(a);
      }
    }
    anomalies.sort((a, b) -> Double.compare(
      Math.abs((double) b.get("zScore")),
      Math.abs((double) a.get("zScore"))));
    return anomalies;
  }

  /**
   * Correlations entre secteurs (utilise par la heatmap).
   * Retourne une matrice prete a l'emploi cote frontend.
   */
  public Map<String, Object> matriceCorrelations(Portefeuille portefeuille) {
    Etat etat = lireEtat(portefeuille, null, null);
    Map<SecteurMapping.Secteur, Double> parSecteur = expositionParSecteur(etat);
    List<String> libelles = parSecteur.keySet().stream()
      .map(s -> s.libelle).toList();
    List<CorrelationSecteurs> paires = correlationsSecteurs(etat);

    // Matrice n x n (1 sur la diagonale)
    double[][] matrice = new double[libelles.size()][libelles.size()];
    for (int i = 0; i < libelles.size(); i++) {
      for (int j = 0; j < libelles.size(); j++) {
        if (i == j) {
          matrice[i][j] = 1.0;
        } else {
          String a = libelles.get(i), b = libelles.get(j);
          double val = 0;
          for (CorrelationSecteurs c : paires) {
            if ((c.secteurA().equals(a) && c.secteurB().equals(b))
              || (c.secteurA().equals(b) && c.secteurB().equals(a))) {
              val = c.correlation();
              break;
            }
          }
          matrice[i][j] = val;
        }
      }
    }

    Map<String, Object> resultat = new LinkedHashMap<>();
    resultat.put("secteurs", libelles);
    resultat.put("matrice", matrice);
    return resultat;
  }

  // ------------------------------------------------------------------ petits outils

  private static double pourcent(double partie, double total) {
    return total <= 0 ? 0 : partie / total * 100;
  }

  private static Double enUsdt(Double pct, double total) {
    return pct == null ? null : pct / 100 * total;
  }

  private static double r2(double v) {
    return BigDecimal.valueOf(v).setScale(2, RoundingMode.HALF_UP).doubleValue();
  }

  private static Double arrondi(Double v) {
    return v == null ? null : r2(v);
  }

  private static String court(String symbole) {
    return symbole.endsWith("USDT") ? symbole.substring(0, symbole.length() - 4) : symbole;
  }

  private static String texte(Double v) {
    return BigDecimal.valueOf(v).stripTrailingZeros().toPlainString();
  }
}
