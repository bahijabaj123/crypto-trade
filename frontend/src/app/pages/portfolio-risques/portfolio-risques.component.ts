import { DecimalPipe } from '@angular/common';
import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';

import { PageBreadcrumbComponent } from '../../shared/components/common/page-breadcrumb/page-breadcrumb.component';
import { AnalyseRisque, CorrelationSecteurs } from '../../shared/models/crypto.models';
import { CryptoApiService, messageErreur } from '../../shared/services/crypto-api.service';

interface SuggestionOptimiseur {
  secteur: string;
  poidsActuel: number;
  poidsOptimal: number;
  delta: number;
  action: 'AUGMENTER' | 'RÉDUIRE' | 'GARDER';
  volatilite: number;
}

interface AnomalieSectorielle {
  secteur: string;
  volRecente: number;
  volHistorique: number;
  zScore: number;
  niveau: 'CRITIQUE' | 'ATTENTION';
  message: string;
}

interface MatriceCorrelations {
  secteurs: string[];
  matrice: number[][];
}

@Component({
  selector: 'app-portfolio-risques',
  standalone: true,
  imports: [DecimalPipe, RouterLink, PageBreadcrumbComponent],
  templateUrl: './portfolio-risques.component.html',
  styleUrl: './portfolio-risques.component.css',
})
export class PortfolioRisquesComponent implements OnInit {
  private readonly api = inject(CryptoApiService);

  readonly risque = signal<AnalyseRisque | null>(null);
  readonly optimiseur = signal<SuggestionOptimiseur[]>([]);
  readonly anomalies = signal<AnomalieSectorielle[]>([]);
  readonly matrice = signal<MatriceCorrelations | null>(null);
  readonly erreur = signal<string | null>(null);
  readonly chargement = signal(true);

  /** Score de diversification global (0-100). */
  readonly scoreDiversification = computed(() => {
    const r = this.risque();
    if (!r) return 0;
    const hhiPart = 40 * (1 - Math.min(r.hhiSectoriel, 10000) / 10000);
    const ratioPart = 30 * r.ratioDiversification;
    const expPart = 30 * (1 - Math.min(r.expositionSecteurMaxPct, 100) / 100);
    return Math.round(hhiPart + ratioPart + expPart);
  });

  ngOnInit(): void {
    this.charger();
  }

  charger(): void {
    this.chargement.set(true);
    this.erreur.set(null);

    this.api.getRisque().subscribe({
      next: (r) => {
        this.risque.set(r);
        this.chargement.set(false);
      },
      error: (e) => {
        this.erreur.set(messageErreur(e));
        this.chargement.set(false);
      },
    });

    this.api.getOptimiseur().subscribe({
      next: (o) => this.optimiseur.set(o),
      error: () => this.optimiseur.set([]),
    });

    this.api.getAnomalies().subscribe({
      next: (a) => this.anomalies.set(a),
      error: () => this.anomalies.set([]),
    });

    this.api.getMatriceCorrelations().subscribe({
      next: (m) => this.matrice.set(m),
      error: () => this.matrice.set(null),
    });
  }

  // ---- Helpers d'affichage ----

  couleurHhi(hhi: number): string {
    if (hhi <= 2000) return 'text-success-600 dark:text-success-500';
    if (hhi <= 3333) return 'text-warning-600 dark:text-warning-500';
    return 'text-error-600 dark:text-error-500';
  }

  couleurBarreHhi(hhi: number): string {
    if (hhi <= 2000) return 'bg-success-500';
    if (hhi <= 3333) return 'bg-warning-500';
    return 'bg-error-500';
  }

  largeurHhi(hhi: number): number {
    return Math.min(100, (hhi / 10000) * 100);
  }

  libelleDiv(d: string): string {
    return { BONNE: 'Bonne', MOYENNE: 'Moyenne', FAIBLE: 'Faible', AUCUNE: 'Aucune position' }[d] ?? d;
  }

  couleurAction(action: string): string {
    if (action === 'AUGMENTER') return 'bg-success-500 text-white';
    if (action === 'RÉDUIRE') return 'bg-error-500 text-white';
    return 'bg-gray-400 text-white';
  }

  couleurNiveauAnomalie(niveau: string): string {
    return niveau === 'CRITIQUE'
      ? 'border-error-300 bg-error-50 dark:border-error-500/40 dark:bg-error-500/10'
      : 'border-warning-300 bg-warning-50 dark:border-warning-500/40 dark:bg-warning-500/10';
  }

  couleurTexteAnomalie(niveau: string): string {
    return niveau === 'CRITIQUE'
      ? 'text-error-700 dark:text-error-400'
      : 'text-warning-700 dark:text-warning-400';
  }

  /** Couleur de fond d'une cellule de heatmap (-1 a +1). */
  couleurHeatmap(corr: number): string {
    const abs = Math.abs(corr);
    if (abs > 0.7) return '#ef4444';
    if (abs > 0.4) return '#f59e0b';
    if (abs > 0.2) return '#eab308';
    if (abs > 0.05) return '#84cc16';
    return '#22c55e';
  }

  couleurTexteHeatmap(corr: number): string {
    return Math.abs(corr) > 0.4 ? '#ffffff' : '#1f2937';
  }

  libelleCorrelation(corr: number): string {
    const abs = Math.abs(corr);
    if (abs > 0.7) return 'Très corrélés';
    if (abs > 0.4) return 'Corrélés';
    if (abs > 0.2) return 'Faiblement corrélés';
    return 'Décorrélés';
  }

  /** Nom court d'un secteur (premier mot) pour la heatmap. */
  courtSecteur(s: string): string {
    return s.split(' ')[0];
  }

  /** Couleur du score de diversification. */
  couleurScore(score: number): string {
    if (score >= 70) return 'from-success-500 to-success-700';
    if (score >= 40) return 'from-warning-500 to-warning-700';
    return 'from-error-500 to-error-700';
  }

  libelleScore(score: number): string {
    if (score >= 70) return 'Excellente';
    if (score >= 40) return 'Moyenne';
    return 'Faible';
  }
}