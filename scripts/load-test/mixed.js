// 혼합 시험: 핀 1,000개 마일섬(HOT)에 몰리는 동안 작은 마일섬(SMALL)의 응답 시간을 잰다
//  PHASE=A  HOT만 (HOT_VUS명)   PHASE=B  HOT(HOT_VUS) + SMALL(SMALL_VUS) 동시   PHASE=S  SMALL만 (SMALL_VUS명, HOT 불필요)
import http from 'k6/http';
import { check } from 'k6';
const BASE = __ENV.BASE, HOT = __ENV.HOT, PHASE = __ENV.PHASE || 'A';
if ((BASE || '').match(/milero\.kr|13\.124\.26\.141/) && __ENV.CONFIRM_PROD !== 'yes') throw new Error('운영(milero.kr)에 쏘려면 -e CONFIRM_PROD=yes 가 필요합니다');
const HOT_VUS = Number(__ENV.HOT_VUS || 200), SMALL_VUS = Number(__ENV.SMALL_VUS || 50);
const small = PHASE === 'A' ? [] : JSON.parse(open('small.json')); // 작은 마일섬 id 배열 파일. PHASE=A는 필요 없음
const stg = (n) => [{ duration: '15s', target: n }, { duration: '2m', target: n }, { duration: '15s', target: 0 }];
const sc = {};
if (PHASE !== 'S') sc.hot = { executor: 'ramping-vus', exec: 'hot', stages: stg(HOT_VUS) };
if (PHASE === 'B' || PHASE === 'S') sc.small = { executor: 'ramping-vus', exec: 'smallMap', stages: stg(SMALL_VUS) };
export const options = { scenarios: sc, summaryTrendStats: ['avg', 'med', 'p(90)', 'p(95)', 'max'] };
export function hot() {
  const r = http.get(`${BASE}/api/milemaps/${HOT}`, { tags: { name: 'HOT' } });
  check(r, { ok: (x) => x.status === 200 });
}
export function smallMap() {
  const id = small[Math.floor(Math.random() * small.length)];
  const r = http.get(`${BASE}/api/milemaps/${id}`, { tags: { name: 'SMALL' } });
  check(r, { ok: (x) => x.status === 200 });
}
