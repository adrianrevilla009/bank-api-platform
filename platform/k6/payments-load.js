// Prueba de carga: k6 run platform/k6/payments-load.js -e BASE_URL=http://localhost:8080 -e TOKEN=<jwt>
// Los umbrales (thresholds) son el objetivo de nivel de servicio: si no se cumplen, la prueba falla.
import http from 'k6/http';
import { check, sleep } from 'k6';
import { uuidv4 } from 'https://jslib.k6.io/k6-utils/1.4.0/index.js';

export const options = {
  stages: [
    { duration: '1m', target: 20 },   // subida
    { duration: '3m', target: 50 },   // carga sostenida
    { duration: '30s', target: 0 },
  ],
  thresholds: {
    http_req_failed: ['rate<0.01'],           // menos del 1 % de errores
    http_req_duration: ['p(95)<800', 'p(99)<1500'],
    'checks{type:idempotent}': ['rate>0.99'], // los reintentos devuelven siempre el mismo pago
  },
};

const BASE = __ENV.BASE_URL || 'http://localhost:8080';
const headers = (key) => ({
  Authorization: `Bearer ${__ENV.TOKEN}`,
  'Content-Type': 'application/json',
  'Idempotency-Key': key,
});

export default function () {
  const key = uuidv4();
  const body = JSON.stringify({
    debtorAccountId: 'aaaaaaaa-0000-0000-0000-000000000001',
    creditorIban: 'DE89370400440532013000',
    amount: { amount: '1.00', currency: 'EUR' },
    reference: 'carga',
  });

  const first = http.post(`${BASE}/v1/payments`, body, { headers: headers(key) });
  check(first, { 'creado (201)': (r) => r.status === 201 });

  // Repetir la misma petición con la misma clave debe devolver el MISMO pago, sin cobrar dos veces.
  const second = http.post(`${BASE}/v1/payments`, body, { headers: headers(key) });
  check(second, { 'mismo pago': (r) => second.status === 201 && r.json('id') === first.json('id') }, { type: 'idempotent' });

  sleep(1);
}
