import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { API_BASE } from './auth.service';

export interface VerificationAudit {
  ok: boolean;
  total: number;
  premiereAnomalie: number | null;
  raison: string;
  empreinteTete: string;
  verifieLe: number;
  modeDemo: boolean;
}

export interface LigneAudit {
  seq: number;
  horodatage: number;
  acteur: string;
  action: string;
  detail: string;
  empreinte: string;
  empreintePrecedente: string;
}

@Injectable({ providedIn: 'root' })
export class AdminAuditService {
  private readonly http = inject(HttpClient);
  private readonly base = `${API_BASE}/admin/audit`;

  verifier() { return this.http.get<VerificationAudit>(`${this.base}/verify`); }
  lignes(limite = 100) { return this.http.get<LigneAudit[]>(`${this.base}?limite=${limite}`); }
  falsifier(seq: number) { return this.http.post<{ lignesModifiees: number }>(`${this.base}/demo/alterer/${seq}`, {}); }
  reinitialiser() { return this.http.post<{ ok: boolean }>(`${this.base}/demo/reinitialiser`, {}); }
}
