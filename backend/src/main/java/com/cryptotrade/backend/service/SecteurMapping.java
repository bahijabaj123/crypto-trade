package com.cryptotrade.backend.service;

import java.util.Locale;

/**
 * Classement des actifs par secteur.
 * Permet la gestion de risque multi-secteurs (cahier des charges §3.2) :
 *  - exposition par secteur
 *  - HHI sectoriel
 *  - contrôle avant ordre (refus si un secteur dépasse 40%)
 *  - corrélation entre secteurs
 */
public final class SecteurMapping {

  public enum Secteur {
    LAYER1("Layer 1 / Smart Contract"),
    DEFI("DeFi"),
    PAIEMENTS("Paiements / Interopérabilité"),
    STABLECOINS("Stablecoins"),
    MEME("Meme coins"),
    ACTIONS_TECH("Actions - Technologie"),
    ACTIONS_ENERGIE("Actions - Énergie"),
    ACTIONS_SANTE("Actions - Santé"),
    ACTIONS_FINANCE("Actions - Finance"),
    FOREX("Forex"),
    MATIERES_ENERGIE("Matières - Énergie"),
    MATIERES_METAUX("Matières - Métaux"),
    MATIERES_AGRI("Matières - Agricole"),
    AUTRE("Autre");

    public final String libelle;
    Secteur(String libelle) { this.libelle = libelle; }
  }

  private SecteurMapping() {}

  public static Secteur secteurDe(String symbole) {
    if (symbole == null) return Secteur.AUTRE;
    String s = symbole.trim().toUpperCase(Locale.ROOT);

    // --- Crypto
    if (s.startsWith("BTC") || s.startsWith("ETH") || s.startsWith("BNB")
      || s.startsWith("SOL") || s.startsWith("AVAX") || s.startsWith("MATIC")
      || s.startsWith("DOT") || s.startsWith("NEAR") || s.startsWith("ATOM"))
      return Secteur.LAYER1;

    if (s.startsWith("UNI") || s.startsWith("AAVE") || s.startsWith("MKR")
      || s.startsWith("COMP") || s.startsWith("LINK") || s.startsWith("CRV")
      || s.startsWith("SUSHI") || s.startsWith("SNX"))
      return Secteur.DEFI;

    if (s.startsWith("XRP") || s.startsWith("ADA") || s.startsWith("XLM")
      || s.startsWith("ALGO") || s.startsWith("VET"))
      return Secteur.PAIEMENTS;

    if (s.startsWith("USDT") || s.startsWith("USDC") || s.startsWith("DAI")
      || s.startsWith("BUSD") || s.startsWith("TUSD"))
      return Secteur.STABLECOINS;

    if (s.startsWith("DOGE") || s.startsWith("SHIB") || s.startsWith("PEPE")
      || s.startsWith("FLOKI") || s.startsWith("BONK"))
      return Secteur.MEME;

    // --- Actions
    if (s.equals("AAPL") || s.equals("MSFT") || s.equals("GOOGL") || s.equals("NVDA")
      || s.equals("META") || s.equals("AMZN") || s.equals("TSLA") || s.equals("AMD"))
      return Secteur.ACTIONS_TECH;

    if (s.equals("XOM") || s.equals("CVX") || s.equals("TOTAL") || s.equals("COP")
      || s.equals("SLB") || s.equals("BP"))
      return Secteur.ACTIONS_ENERGIE;

    if (s.equals("JNJ") || s.equals("PFE") || s.equals("SAN") || s.equals("MRK")
      || s.equals("ABBV") || s.equals("NVS"))
      return Secteur.ACTIONS_SANTE;

    if (s.equals("JPM") || s.equals("BAC") || s.equals("WFC") || s.equals("GS")
      || s.equals("MS") || s.equals("C"))
      return Secteur.ACTIONS_FINANCE;

    // --- Forex (contient une paire)
    if (s.contains("/") || s.contains("USD") || s.contains("EUR")
      || s.contains("GBP") || s.contains("JPY") || s.contains("CHF"))
      return Secteur.FOREX;

    // --- Matières premières
    if (s.equals("GC=F") || s.equals("SI=F") || s.equals("XAUUSD")
      || s.equals("XAGUSD") || s.equals("PL=F"))
      return Secteur.MATIERES_METAUX;

    if (s.equals("CL=F") || s.equals("NG=F") || s.equals("BRENT")
      || s.equals("WTI") || s.equals("HO=F"))
      return Secteur.MATIERES_ENERGIE;

    if (s.equals("ZC=F") || s.equals("ZW=F") || s.equals("ZS=F") || s.equals("KC=F"))
      return Secteur.MATIERES_AGRI;

    return Secteur.AUTRE;
  }
}
