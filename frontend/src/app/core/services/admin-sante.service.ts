import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpHeaders } from '@angular/common/http';
import { Observable } from 'rxjs';
import { AuthService, API_BASE } from './auth.service';

export interface SanteData {
  timestamp: string;
  scoreSanteGlobal: number;
  joueursConnectes: number;
  baseDonnees: { status: string; latence: number; erreur?: string };
  binance: { status: string; latence: number; cacheHitRatio: number; erreur?: string };
  tradingEngine: { ordresParSeconde: number; latenceExecutionMs: number; totalOrdresDefi: number };
  coachIA: { status: string; modeDegrade: boolean };
  securite: {
    verrouillageActif: boolean;
    dureeVerrouMin: number;
    requetesBloqueesRateLimit: number;
    tentativesModulesInterdits: number;
  };
  audit: { status: string; totalLignes: number; modeDemo: boolean };
  systeme: { memoireUtiliseeMb: number; memoireMaxMb: number; pourcentageMemoire: number; uptimeSec: number };
}

@Injectable({ providedIn: 'root' })
export class AdminSanteService {
  private http = inject(HttpClient);
  private auth = inject(AuthService);
  private apiUrl = `${API_BASE}/admin/sante`;

  getSante(): Observable<SanteData> {
    const jeton = this.auth.jeton;
    let headers = new HttpHeaders();
    if (jeton) {
      headers = headers.set('Authorization', `Bearer ${jeton}`);
    }
    return this.http.get<SanteData>(this.apiUrl, { headers });
  }
}