import http from 'k6/http';
import { check, sleep } from 'k6';

export const options = {
  vus: 20,
  duration: '30s',
  thresholds: {
    http_req_failed: ['rate<0.10'],
    http_req_duration: ['p(95)<3000'],
  },
};

// URL de ton backend en local
const BASE_URL = 'http://localhost:8081/api';

export default function () {
  // 1. Connexion (avec le nouveau compte de test)
  const loginPayload = JSON.stringify({
    email: 'k6@test.com',
    motDePasse: 'Password123!',
  });
  
  const loginRes = http.post(`${BASE_URL}/auth/login`, loginPayload, {
    headers: { 'Content-Type': 'application/json' },
  });

  check(loginRes, { 'Login réussi (200)': (r) => r.status === 200 });

  // On récupère le token
  const token = loginRes.json('jeton') || loginRes.json('token');
  
  if (token) {
    const authHeaders = {
      'Content-Type': 'application/json',
      'Authorization': `Bearer ${token}`,
    };
    // 2. Appel d'une route protégée
    const profileRes = http.get(`${BASE_URL}/auth/me`, { headers: authHeaders });
    check(profileRes, { 'Profil accessible (200)': (r) => r.status === 200 });
  }

  sleep(1);
}