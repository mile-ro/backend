// 인기 링크 첫 공개: 캐시가 빈 핀 1,000개 마일섬에 N명이 같은 순간에 처음 연다. 3회 반복(사이에 캐시 만료 대기)
import http from 'k6/http';
import { check, sleep } from 'k6';
const BASE = __ENV.BASE, MAP = __ENV.MAP, N = Number(__ENV.N || 300);
if ((BASE || '').match(/milero\.kr|13\.124\.26\.141/) && __ENV.CONFIRM_PROD !== 'yes') throw new Error('운영(milero.kr)에 쏘려면 -e CONFIRM_PROD=yes 가 필요합니다');
export const options = {
  scenarios: ['b1', 'b2', 'b3'].reduce((a, n, i) => { a[n] = { executor: 'per-vu-iterations', vus: N, iterations: 1, startTime: (i * 25) + 's', maxDuration: '24s', tags: { burst: n } }; return a; }, {}),
  thresholds: ['b1', 'b2', 'b3'].reduce((a, n) => { a[`http_req_waiting{burst:${n}}`] = ['max>=0']; a[`http_req_duration{burst:${n}}`] = ['max>=0']; a[`http_req_failed{burst:${n}}`] = ['rate>=0']; return a; }, {}),
  summaryTrendStats: ['avg', 'med', 'p(90)', 'p(95)', 'max'],
};
export default function () { const r = http.get(`${BASE}/api/milemaps/${MAP}`); check(r, { ok: (x) => x.status === 200 }); }
