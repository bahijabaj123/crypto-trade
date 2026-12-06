import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpHeaders } from '@angular/common/http';
import { Observable } from 'rxjs';
import { AuthService } from './auth.service';

export interface SanteData {
  timestamp: string;
  baseDonnees: { status: string; latence: number; erreur?: string };
  binance: { status: string; latence: number; erreur?: string };
  coachIA: { status: string; modeDegrade: boolean };
  securite: { verrouillageActif: boolean; dureeVerrouMin: number };
  audit: { status: string; totalLignes: number; modeDemo: boolean };
  systeme: { memoireUtiliseeMb: number; memoireMaxMb: number; pourcentageMemoire: number };
}

@Injectable({ providedIn: 'root' })
export class AdminSanteService {
  private http = inject(HttpClient);
  private auth = inject(AuthService);
  private apiUrl = '/api/admin/sante';

  getSante(): Observable<SanteData> {
    const jeton = this.auth.jeton;
    
    // On crée un objet HttpHeaders vide par défaut
    let headers = new HttpHeaders();
    
    // Si on a un jeton, on ajoute le header
    if (jeton) {
      headers = headers.set('Authorization', `Bearer ${jeton}`);
    }

    // On passe l'objet HttpHeaders (qui est toujours valide)
    return this.http.get<SanteData>(this.apiUrl, { headers });
  }
}