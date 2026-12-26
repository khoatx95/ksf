// PRD-018 NFR-001: at 500 requests per second, ingestion answers within 200 ms at p95.
//
// Needs a clickstream source with the option rate.per-minute 60000 (services/etl/RUNBOOK.md):
//   BASE_URL=http://127.0.0.1:18121 SOURCE=load API_KEY=... scripts/check-performance.sh services
import { check } from 'k6';
import http from 'k6/http';

const url = `${__ENV.BASE_URL}/v1/events/clickstream/${__ENV.SOURCE}`;
const params = { headers: { 'Content-Type': 'application/json', 'X-Api-Key': __ENV.API_KEY } };

const rate = Number(__ENV.RATE || 500);

export const options = {
  scenarios: {
    // A JVM that just started compiles its code first; this phase has no thresholds.
    warmup: {
      executor: 'ramping-arrival-rate',
      startRate: 10,
      timeUnit: '1s',
      stages: [{ target: rate, duration: '30s' }],
      preAllocatedVUs: 200,
      gracefulStop: '5s',
    },
    // Requests arrive at their rate, whether or not earlier ones were answered.
    senders: {
      executor: 'constant-arrival-rate',
      startTime: '35s',
      rate,
      timeUnit: '1s',
      duration: __ENV.DURATION || '60s',
      preAllocatedVUs: 200,
      maxVUs: 500,
    },
  },
  thresholds: {
    'http_req_duration{scenario:senders}': ['p(95)<200'],
    'dropped_iterations{scenario:senders}': ['count<30'],
    checks: ['rate>0.999'],
  },
};

export default function () {
  const event = {
    id: `${__VU}-${__ITER}`,
    sessionId: `s-${__VU}`,
    action: 'view',
    page: '/pricing',
    occurredAt: new Date().toISOString(),
  };
  const answer = http.post(url, JSON.stringify([event]), params);
  check(answer, { stored: (response) => response.status === 202 });
}
