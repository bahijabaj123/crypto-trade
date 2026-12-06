import { Component, OnInit, OnDestroy, inject, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { NgApexchartsModule } from 'ng-apexcharts';
import { AdminSanteService, SanteData } from '../../core/services/admin-sante.service';
import { interval, Subscription } from 'rxjs';

@Component({
  selector: 'app-admin-sante',
  standalone: true,
  imports: [CommonModule, NgApexchartsModule],
  template: `
<div class="p-4 md:p-6 space-y-6 text-gray-800 dark:text-gray-200">

  <!-- En-tête -->
  <div class="flex flex-wrap items-center justify-between gap-3 bg-white dark:bg-white/[0.03] p-5 rounded-2xl border border-gray-200 dark:border-gray-800 shadow-sm">
    <div>
      <h1 class="text-2xl font-black text-gray-800 dark:text-white/90">Santé du Système & Conformité</h1>
      <p class="text-sm text-gray-500 dark:text-gray-400 mt-1">
        Monitoring en direct · Dernière mise à jour : <span class="font-mono font-bold text-brand-500">{{ data()?.timestamp | date:'HH:mm:ss' }}</span>
      </p>
    </div>
    <div class="flex items-center gap-2 px-3 py-1.5 rounded-full bg-green-50 dark:bg-green-500/10 border border-green-200 dark:border-green-500/30">
      <span class="w-2.5 h-2.5 rounded-full bg-green-500 animate-pulse"></span>
      <span class="text-xs text-green-600 dark:text-green-400 font-bold uppercase tracking-wider">En direct</span>
    </div>
  </div>

  @if (data(); as d) {
    <!-- CARTES KPIs HAUT -->
    <div class="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-4 gap-4">
      <!-- Base de données -->
      <div class="bg-white dark:bg-white/[0.03] border border-gray-200 dark:border-gray-800 rounded-2xl p-5 flex flex-col justify-between shadow-sm">
        <div class="flex items-center gap-2 mb-3">
          <div class="p-2 rounded-lg bg-blue-50 dark:bg-blue-500/10 text-blue-500">
            <svg class="w-5 h-5" fill="none" stroke="currentColor" viewBox="0 0 24 24"><path stroke-linecap="round" stroke-linejoin="round" stroke-width="2" d="M4 7v10c0 2.21 3.582 4 8 4s8-1.79 8-4V7M4 7c0 2.21 3.582 4 8 4s8-1.79 8-4M4 7c0-2.21 3.582-4 8-4s8 1.79 8 4zm0 5c0 2.21 3.582 4 8 4s8-1.79 8-4"></path></svg>
          </div>
          <p class="text-xs font-bold uppercase text-gray-500 dark:text-gray-400 tracking-wider">Base de données</p>
        </div>
        <div class="flex items-end justify-between">
          <span class="font-black text-2xl" [class]="d.baseDonnees.status === 'OK' ? 'text-green-500' : 'text-red-500'">{{ d.baseDonnees.status }}</span>
          <span class="text-sm font-mono text-gray-500 dark:text-gray-400">{{ d.baseDonnees.latence }} ms</span>
        </div>
      </div>
      <!-- Binance API -->
      <div class="bg-white dark:bg-white/[0.03] border border-gray-200 dark:border-gray-800 rounded-2xl p-5 flex flex-col justify-between shadow-sm">
        <div class="flex items-center gap-2 mb-3">
          <div class="p-2 rounded-lg bg-amber-50 dark:bg-amber-500/10 text-amber-500">
            <svg class="w-5 h-5" fill="none" stroke="currentColor" viewBox="0 0 24 24"><path stroke-linecap="round" stroke-linejoin="round" stroke-width="2" d="M13 7h8m0 0v8m0-8l-8 8-4-4-6 6"></path></svg>
          </div>
          <p class="text-xs font-bold uppercase text-gray-500 dark:text-gray-400 tracking-wider">API Binance</p>
        </div>
        <div class="flex items-end justify-between">
          <span class="font-black text-2xl" [class]="d.binance.status === 'OK' ? 'text-green-500' : 'text-red-500'">{{ d.binance.status }}</span>
          <span class="text-sm font-mono text-gray-500 dark:text-gray-400">{{ d.binance.latence }} ms</span>
        </div>
      </div>
      <!-- Coach IA -->
      <div class="bg-white dark:bg-white/[0.03] border border-gray-200 dark:border-gray-800 rounded-2xl p-5 flex flex-col justify-between shadow-sm">
        <div class="flex items-center gap-2 mb-3">
          <div class="p-2 rounded-lg bg-purple-50 dark:bg-purple-500/10 text-purple-500">
            <svg class="w-5 h-5" fill="none" stroke="currentColor" viewBox="0 0 24 24"><path stroke-linecap="round" stroke-linejoin="round" stroke-width="2" d="M9.663 17h4.673M12 3v1m6.364 1.636l-.707.707M21 12h-1M4 12H3m3.343-5.657l-.707-.707m2.828 9.9a5 5 0 117.072 0l-.548.547A3.374 3.374 0 0014 18.469V19a2 2 0 11-4 0v-.531c0-.895-.356-1.754-.988-2.386l-.548-.547z"></path></svg>
          </div>
          <p class="text-xs font-bold uppercase text-gray-500 dark:text-gray-400 tracking-wider">Coach IA (Groq)</p>
        </div>
        <div class="flex items-end justify-between">
          <span class="font-black text-2xl" [class]="d.coachIA.status === 'OK' ? 'text-green-500' : 'text-amber-500'">{{ d.coachIA.status }}</span>
          @if (d.coachIA.modeDegrade) {
            <span class="text-[10px] px-2 py-0.5 bg-amber-100 dark:bg-amber-500/20 text-amber-600 dark:text-amber-300 rounded border border-amber-300 dark:border-amber-500/40 font-bold">DÉGRADÉ</span>
          }
        </div>
      </div>
      <!-- Audit -->
      <div class="bg-white dark:bg-white/[0.03] border border-gray-200 dark:border-gray-800 rounded-2xl p-5 flex flex-col justify-between shadow-sm">
        <div class="flex items-center gap-2 mb-3">
          <div class="p-2 rounded-lg bg-emerald-50 dark:bg-emerald-500/10 text-emerald-500">
            <svg class="w-5 h-5" fill="none" stroke="currentColor" viewBox="0 0 24 24"><path stroke-linecap="round" stroke-linejoin="round" stroke-width="2" d="M9 12l2 2 4-4m5.618-4.016A11.955 11.955 0 0112 2.944a11.955 11.955 0 01-8.618 3.04A12.02 12.02 0 003 9c0 5.591 3.824 10.29 9 11.622 5.176-1.332 9-6.03 9-11.622 0-1.042-.133-2.052-.382-3.016z"></path></svg>
          </div>
          <p class="text-xs font-bold uppercase text-gray-500 dark:text-gray-400 tracking-wider">Journal d'audit</p>
        </div>
        <div class="flex items-end justify-between">
          <span class="font-black text-2xl" [class]="d.audit.status === 'INTÈGRE' ? 'text-green-500' : 'text-red-500'">{{ d.audit.status }}</span>
          <span class="text-sm font-mono text-gray-500 dark:text-gray-400">{{ d.audit.totalLignes }} lignes</span>
        </div>
      </div>
    </div>

    <!-- GRILLE DE DÉTAILS (3 colonnes) -->
    <div class="grid grid-cols-1 lg:grid-cols-3 gap-6">
      
      <!-- Carte 1 : Jauge mémoire -->
      <div class="bg-white dark:bg-white/[0.03] border border-gray-200 dark:border-gray-800 rounded-2xl p-5 flex flex-col items-center shadow-sm">
        <p class="text-xs font-bold uppercase text-gray-500 dark:text-gray-400 tracking-wider mb-4 self-start">Mémoire JVM</p>
        <apx-chart
          [series]="[d.systeme.pourcentageMemoire]"
          [chart]="{ type: 'radialBar', height: 220, background: 'transparent' }"
          [plotOptions]="{ radialBar: { hollow: { size: '65%', background: 'transparent' }, track: { background: 'transparent' }, dataLabels: { name: { show: false }, value: { fontSize: '28px', color: '#6366f1', fontWeight: '900', offsetY: 5 } } } }"
          [colors]="d.systeme.pourcentageMemoire > 80 ? ['#ef4444'] : ['#6366f1']"
          [labels]="['Utilisée']"
          [theme]="{ mode: 'dark' }">
        </apx-chart>
        <p class="text-sm text-gray-500 dark:text-gray-400 mt-2 font-mono">
          <span class="font-bold text-gray-800 dark:text-white">{{ d.systeme.memoireUtiliseeMb }} Mo</span> / {{ d.systeme.memoireMaxMb }} Mo
        </p>
        <p class="text-[10px] text-gray-400 mt-1">Uptime : {{ d.systeme.uptimeSec / 60 | number:'1.0-0' }} min</p>
      </div>

      <!-- Carte 2 : Performance Salle de Marché & Cache -->
      <div class="bg-white dark:bg-white/[0.03] border border-gray-200 dark:border-gray-800 rounded-2xl p-5 flex flex-col justify-between shadow-sm">
        <div class="flex items-center justify-between mb-4">
          <p class="text-xs font-bold uppercase text-gray-500 dark:text-gray-400 tracking-wider">Moteur de Trading & Cache</p>
          <span class="px-2.5 py-1 text-xs font-bold rounded-full bg-brand-500/10 text-brand-500">
            {{ d.joueursConnectes }} joueurs
          </span>
        </div>

        <div class="space-y-4">
          <!-- Cache Hit Ratio -->
          <div>
            <div class="flex justify-between text-xs mb-1">
              <span class="text-gray-500 dark:text-gray-400">Efficacité Cache Cotations</span>
              <span class="font-mono font-bold text-emerald-500">{{ d.binance.cacheHitRatio }}%</span>
            </div>
            <div class="w-full bg-gray-200 dark:bg-gray-700 rounded-full h-2">
              <div class="bg-emerald-500 h-2 rounded-full transition-all duration-500" [style.width.%]="d.binance.cacheHitRatio"></div>
            </div>
          </div>

          <!-- Vitesse d'exécution -->
          <div class="grid grid-cols-2 gap-3 pt-2 border-t border-gray-100 dark:border-gray-800">
            <div>
              <p class="text-[11px] text-gray-400 uppercase">Débit Ordres</p>
              <p class="text-xl font-black text-gray-800 dark:text-white">{{ d.tradingEngine.ordresParSeconde }} <span class="text-xs font-normal text-gray-400">TPS</span></p>
            </div>
            <div>
              <p class="text-[11px] text-gray-400 uppercase">Exécution Ordre</p>
              <p class="text-xl font-black text-blue-500">{{ d.tradingEngine.latenceExecutionMs }} <span class="text-xs font-normal text-gray-400">ms</span></p>
            </div>
          </div>
        </div>
      </div>

      <!-- Carte 3 : Bouclier Anti-Triche & SLA -->
      <div class="bg-white dark:bg-white/[0.03] border border-gray-200 dark:border-gray-800 rounded-2xl p-5 flex flex-col justify-between shadow-sm">
        <div class="flex items-center justify-between mb-4">
          <p class="text-xs font-bold uppercase text-gray-500 dark:text-gray-400 tracking-wider">Bouclier Anti-Triche</p>
          <span class="text-xs font-mono font-bold px-2 py-0.5 rounded bg-emerald-500/10 text-emerald-500">
            SLA {{ d.scoreSanteGlobal }}/100
          </span>
        </div>

        <div class="space-y-2.5 text-sm">
          <div class="flex justify-between items-center p-2.5 rounded-xl bg-gray-50 dark:bg-white/[0.02]">
            <span class="text-gray-500 dark:text-gray-400 text-xs">Spams bloqués (Rate Limit)</span>
            <span class="font-mono font-bold text-amber-500">{{ d.securite.requetesBloqueesRateLimit }}</span>
          </div>
          <div class="flex justify-between items-center p-2.5 rounded-xl bg-gray-50 dark:bg-white/[0.02]">
            <span class="text-gray-500 dark:text-gray-400 text-xs">Accès modules verrouillés</span>
            <span class="font-mono font-bold text-red-500">{{ d.securite.tentativesModulesInterdits }}</span>
          </div>
          <div class="flex justify-between items-center p-2.5 rounded-xl bg-gray-50 dark:bg-white/[0.02]">
            <span class="text-gray-500 dark:text-gray-400 text-xs">Ordres validés (Défi)</span>
            <span class="font-mono font-bold text-gray-800 dark:text-white">{{ d.tradingEngine.totalOrdresDefi }}</span>
          </div>
        </div>
      </div>

    </div>
  } @else {
    <div class="flex flex-col items-center justify-center py-20 gap-4">
      <div class="w-10 h-10 border-4 border-brand-500 border-t-transparent rounded-full animate-spin"></div>
      <p class="text-sm text-gray-500 dark:text-gray-400 animate-pulse">Connexion au serveur de monitoring...</p>
    </div>
  }
</div>
  `
})
export class AdminSanteComponent implements OnInit, OnDestroy {
  private api = inject(AdminSanteService);
  readonly data = signal<SanteData | null>(null);
  private sub?: Subscription;

  ngOnInit() {
    this.charger();
    this.sub = interval(5000).subscribe(() => this.charger());
  }

  ngOnDestroy() {
    this.sub?.unsubscribe();
  }

  private charger() {
    this.api.getSante().subscribe({
      next: (d) => this.data.set(d),
      error: (err) => console.error('Erreur santé', err)
    });
  }
}