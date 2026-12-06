// Local (ng serve) ET Docker : le backend est toujours sur http://localhost:8081.
// En ligne (Vercel) : le backend est sur Render.
const hote = typeof location !== 'undefined' ? location.hostname : '';
const enLocal = hote === 'localhost' || hote === '127.0.0.1';

export const API_URL = enLocal
  ? 'http://localhost:8081'
  : 'https://crypto-trade-6efj.onrender.com';