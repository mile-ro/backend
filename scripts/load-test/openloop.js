// 열린 도착률(open-loop) 시험: 서버가 느려져도 요청 도착률은 그대로. 작은 마일섬 무작위 조회.
import http from 'k6/http';
import { check } from 'k6';
const BASE = __ENV.BASE;
if ((BASE || '').match(/milero\.kr|13\.124\.26\.141/) && __ENV.CONFIRM_PROD !== 'yes') throw new Error('운영(milero.kr)에 쏘려면 -e CONFIRM_PROD=yes 가 필요합니다');
const ids = JSON.parse(open(__ENV.FILE));
const RATES = (__ENV.RATES || '100,200,400,600,800').split(',').map(Number);
const DUR = __ENV.DUR || '90s';
const GAP = 10; // 단계 사이 10초 쉼
const sc = {}, th = { http_req_failed: [{ threshold: 'rate<0.05', abortOnFail: true, delayAbortEval: '20s' }] };
let off = 0;
const durS = Number(DUR.replace('s', ''));
RATES.forEach((r) => {
  const n = 'r' + r;
  sc[n] = { executor: 'constant-arrival-rate', rate: r, timeUnit: '1s', duration: DUR, startTime: off + 's',
            preAllocatedVUs: Math.max(50, Math.ceil(r / 2)), maxVUs: 2500, tags: { stage: n } };
  th[`http_req_duration{stage:${n}}`] = ['max>=0'];
  th[`http_req_waiting{stage:${n}}`] = ['max>=0'];
  th[`http_req_failed{stage:${n}}`] = ['rate>=0'];
  off += durS + GAP;
});
export const options = { scenarios: sc, thresholds: th, summaryTrendStats: ['avg', 'med', 'p(90)', 'p(95)', 'p(99)', 'max'] };
export default function () {
  const r = http.get(`${BASE}/api/milemaps/${ids[Math.floor(Math.random() * ids.length)]}`);
  check(r, { ok: (x) => x.status === 200 });
}
