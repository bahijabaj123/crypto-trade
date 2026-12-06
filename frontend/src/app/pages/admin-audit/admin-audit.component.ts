import { Component, OnDestroy, OnInit, computed, inject, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { Subscription, interval } from 'rxjs';
import { AdminAuditService, LigneAudit, VerificationAudit } from '../../core/services/admin-audit.service';

@Component({
  selector: 'app-admin-audit',
  standalone: true,
  imports: [CommonModule, FormsModule],
  template: `
<div class="p-4 md:p-6 space-y-5 text-gray-200">

  <div class="flex flex-wrap items-center justify-between gap-3">
    <div>
      <h1 class="text-xl font-bold text-white">Traçabilité</h1>
      <p class="text-xs text-gray-500">Journal infalsifiable : chaque ligne est liée à la précédente par une empreinte SHA-256.</p>
    </div>
    <button type="button" (click)="verifier()" [disabled]="verification_en_cours()"
            class="px-3 py-1.5 rounded-lg border border-indigo-400/50 text-indigo-300 text-sm font-semibold hover:bg-indigo-500/10 disabled:opacity-40 transition">
      {{ verification_en_cours() ? 'Vérification…' : 'Vérifier maintenant' }}
    </button>
  </div>

  <!-- ===== BADGE D'INTÉGRITÉ ===== -->
  @if (erreur()) {
    <div class="rounded-xl border border-gray-700 bg-[#0d121c] px-4 py-3 text-sm text-gray-400">
      Impossible de joindre le journal (le serveur est peut-être en train de démarrer). Nouvel essai dans quelques secondes.
    </div>
  } @else if (!verif()) {
    <div class="rounded-xl border border-gray-700 bg-[#0d121c] px-4 py-3 text-sm text-gray-400">Vérification de la chaîne…</div>
  } @else if (verif()!.ok) {
    <div class="rounded-xl border border-emerald-500/40 bg-emerald-500/10 px-4 py-3 flex flex-wrap items-center gap-3">
      <span class="w-3 h-3 rounded-full bg-emerald-400"></span>
      <div>
        <div class="font-bold text-emerald-300">Intégrité OK</div>
        <div class="text-xs text-emerald-200/70">{{ verif()!.total }} ligne(s) vérifiée(s) · {{ verif()!.verifieLe | date:'HH:mm:ss' }}</div>
      </div>
    </div>
  } @else {
    <div class="rounded-xl border border-red-500/50 bg-red-500/10 px-4 py-3 flex flex-wrap items-center gap-3">
      <span class="w-3 h-3 rounded-full bg-red-500 animate-pulse"></span>
      <div>
        <div class="font-bold text-red-300">Altération détectée à la ligne {{ verif()!.premiereAnomalie }}</div>
        <div class="text-xs text-red-200/80">{{ verif()!.raison }}</div>
      </div>
    </div>
  }

  @if (verif()?.empreinteTete) {
    <div class="text-[11px] text-gray-500">
      Empreinte de tête : <span class="font-mono text-gray-400 break-all">{{ verif()!.empreinteTete }}</span>
      <span class="block text-gray-600">Notez cette valeur : si elle change sans nouvelle ligne, des lignes de fin ont été supprimées.</span>
    </div>
  }

  <!-- ===== DÉMONSTRATION (seulement si APP_AUDIT_DEMO=true) ===== -->
  @if (verif()?.modeDemo) {
    <div class="rounded-xl border border-amber-500/30 bg-amber-500/5 px-4 py-3">
      <div class="text-[11px] uppercase tracking-widest text-amber-300 font-bold mb-2">Démonstration</div>
      <div class="flex flex-wrap items-center gap-2 text-sm">
        <span class="text-gray-400">Falsifier la ligne n°</span>
        <input type="number" min="1" [(ngModel)]="seqDemo"
               class="w-20 bg-[#111827] border border-gray-700 rounded-lg px-2 py-1 text-sm" />
        <button type="button" (click)="falsifier()"
                class="px-3 py-1 rounded-lg border border-red-400/50 text-red-300 text-sm hover:bg-red-500/10 transition">Falsifier</button>
        <button type="button" (click)="reinitialiser()"
                class="px-3 py-1 rounded-lg border border-gray-600 text-gray-300 text-sm hover:bg-gray-700/30 transition">Réinitialiser le journal</button>
      </div>
      @if (messageDemo()) { <p class="text-xs text-amber-200/80 mt-2">{{ messageDemo() }}</p> }
    </div>
  }

  <!-- ===== FILTRE + TABLEAU ===== -->
  <div class="flex flex-wrap items-center gap-2">
    <label class="text-xs text-gray-500" for="filtre-action">Action</label>
    <select id="filtre-action" [ngModel]="filtre()" (ngModelChange)="filtre.set($event)"
            class="bg-[#111827] border border-gray-700 rounded-lg px-2 py-1 text-sm">
      <option value="">Toutes</option>
      @for (a of actions(); track a) { <option [value]="a">{{ a }}</option> }
    </select>
    <span class="text-xs text-gray-600">{{ lignesFiltrees().length }} ligne(s) affichée(s) (les 100 dernières)</span>
  </div>

  <div class="rounded-xl border border-gray-800 bg-[#0d121c] overflow-x-auto">
    <table class="w-full text-left text-xs min-w-[760px]">
      <thead class="text-gray-500 uppercase text-[10px] tracking-wider">
        <tr>
          <th class="px-3 py-2">N°</th><th class="px-3 py-2">Date</th><th class="px-3 py-2">Acteur</th>
          <th class="px-3 py-2">Action</th><th class="px-3 py-2">Détail</th><th class="px-3 py-2">Empreinte</th>
        </tr>
      </thead>
      <tbody class="divide-y divide-gray-800/70">
        @for (l of lignesFiltrees(); track l.seq) {
          <tr [class]="l.seq === verif()?.premiereAnomalie ? 'bg-red-500/15' : 'hover:bg-white/[0.03]'">
            <td class="px-3 py-1.5 font-mono text-gray-400">{{ l.seq }}</td>
            <td class="px-3 py-1.5 whitespace-nowrap text-gray-400">{{ l.horodatage | date:'dd/MM HH:mm:ss' }}</td>
            <td class="px-3 py-1.5 font-semibold text-gray-200">{{ l.acteur }}</td>
            <td class="px-3 py-1.5"><span class="px-2 py-0.5 rounded-full border text-[10px] font-bold" [class]="couleur(l.action)">{{ l.action }}</span></td>
            <td class="px-3 py-1.5 text-gray-300">{{ l.detail }}</td>
            <td class="px-3 py-1.5 font-mono text-[10px] text-gray-500" [title]="l.empreinte">{{ l.empreinte.slice(0, 12) }}…</td>
          </tr>
        } @empty {
          <tr><td colspan="6" class="text-center py-6 text-gray-600 italic">Aucun événement enregistré pour le moment.</td></tr>
        }
      </tbody>
    </table>
  </div>
</div>
  `
})
export class AdminAuditComponent implements OnInit, OnDestroy {
  private readonly api = inject(AdminAuditService);
  private abo?: Subscription;

  readonly verif = signal<VerificationAudit | null>(null);
  readonly lignes = signal<LigneAudit[]>([]);
  readonly erreur = signal(false);
  readonly verification_en_cours = signal(false);
  readonly filtre = signal('');
  readonly messageDemo = signal('');
  seqDemo = 1;

  readonly actions = computed(() => [...new Set(this.lignes().map(l => l.action))].sort());
  readonly lignesFiltrees = computed(() => {
    const f = this.filtre();
    return f ? this.lignes().filter(l => l.action === f) : this.lignes();
  });

  ngOnInit(): void {
    this.verifier();
    this.abo = interval(15000).subscribe(() => this.verifier());
  }

  ngOnDestroy(): void { this.abo?.unsubscribe(); }

  verifier(): void {
    this.verification_en_cours.set(true);
    this.api.verifier().subscribe({
      next: v => { this.verif.set(v); this.erreur.set(false); this.verification_en_cours.set(false); },
      error: () => { this.erreur.set(true); this.verification_en_cours.set(false); }
    });
    this.api.lignes(100).subscribe({ next: l => this.lignes.set(l), error: () => {} });
  }

  falsifier(): void {
    this.api.falsifier(Number(this.seqDemo)).subscribe({
      next: r => { this.messageDemo.set(r.lignesModifiees ? `Ligne ${this.seqDemo} falsifiée. Cliquez sur « Vérifier maintenant ».` : 'Cette ligne n’existe pas.'); this.verifier(); },
      error: () => this.messageDemo.set('Refusé : le mode démonstration est désactivé sur le serveur.')
    });
  }

  reinitialiser(): void {
    this.api.reinitialiser().subscribe({
      next: () => { this.messageDemo.set('Journal réinitialisé.'); setTimeout(() => this.verifier(), 400); },
      error: () => this.messageDemo.set('Refusé : le mode démonstration est désactivé sur le serveur.')
    });
  }

  couleur(action: string): string {
    if (action.includes('ECHEC') || action.includes('REFUSEE') || action.includes('VERROUILLE')) return 'border-red-500/40 text-red-300 bg-red-500/10';
    if (action.includes('EXCLUSION') || action.includes('FERMETURE') || action.includes('REINIT') || action.includes('BLOQUE') || action.includes('ROLE')) return 'border-amber-500/40 text-amber-300 bg-amber-500/10';
    if (action === 'ORDRE') return 'border-sky-500/40 text-sky-300 bg-sky-500/10';
    if (action.includes('CONNEXION') || action.includes('INSCRIPTION')) return 'border-emerald-500/40 text-emerald-300 bg-emerald-500/10';
    return 'border-gray-600 text-gray-300 bg-gray-700/20';
  }
}
