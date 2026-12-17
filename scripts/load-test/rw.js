// 쓰기+읽기 혼합(열린 도착률). 읽기: 작은 마일섬 무작위 조회. 쓰기: 새 세션→초안→작성→봉인→즉시 재조회(방금 쓴 편지가 보이는지)
import http from 'k6/http';
import { check } from 'k6';
import exec from 'k6/execution';
import { Counter, Rate } from 'k6/metrics';
const BASE = __ENV.BASE, READ = Number(__ENV.READ || 300), WRITE = Number(__ENV.WRITE || 5), DUR = __ENV.DUR || '180s';
if ((BASE || '').match(/milero\.kr|13\.124\.26\.141/) && __ENV.CONFIRM_PROD !== 'yes') throw new Error('운영(milero.kr)에 쏘려면 -e CONFIRM_PROD=yes 가 필요합니다');
const ids = JSON.parse(open(__ENV.FILE));
const H = { 'Content-Type': 'application/json' };
const sealedOk = new Counter('w_sealed'), stale = new Rate('w_stale_read'), w429 = new Counter('w_429'), wfail = new Counter('w_fail');
export const options = {
  scenarios: {
    read: { executor: 'constant-arrival-rate', exec: 'read', rate: READ, timeUnit: '1s', duration: DUR, preAllocatedVUs: 200, maxVUs: 1500 },
    write: { executor: 'constant-arrival-rate', exec: 'write', rate: WRITE, timeUnit: '1s', duration: DUR, preAllocatedVUs: 60, maxVUs: 400 },
  },
  thresholds: {
    'http_req_duration{name:READ}': ['max>=0'], 'http_req_duration{name:W_DRAFT}': ['max>=0'], 'http_req_duration{name:W_PATCH}': ['max>=0'],
    'http_req_duration{name:W_SEAL}': ['max>=0'], 'http_req_duration{name:W_VIEW}': ['max>=0'], 'http_req_duration{name:W_PRE}': ['max>=0'], 'http_req_duration{name:W_SESSION}': ['max>=0'],
    'http_req_failed{name:READ}': ['rate>=0'],
    http_req_failed: [{ threshold: 'rate<0.1', abortOnFail: true, delayAbortEval: '30s' }],
  },
  summaryTrendStats: ['avg', 'med', 'p(90)', 'p(95)', 'p(99)', 'max'],
};
export function read() {
  const r = http.get(`${BASE}/api/milemaps/${ids[Math.floor(Math.random() * ids.length)]}`, { tags: { name: 'READ' } });
  check(r, { 'read 200': (x) => x.status === 200 });
}
export function write() {
  const s = http.post(`${BASE}/api/sessions`, null, { tags: { name: 'W_SESSION' } });
  if (s.status !== 200 && s.status !== 201) { wfail.add(1); return; }
  // 쓰기마다 서로 다른 마일섬을 돌아가며 쓴다. 같은 마일섬에 다른 작성자가 동시에 쓰면 내 편지 반영 여부를 개수로 가릴 수 없다
  const map = ids[exec.scenario.iterationInTest % ids.length];
  const pre = http.get(`${BASE}/api/milemaps/${map}`, { tags: { name: 'W_PRE' } });
  const n0 = pre.status === 200 ? pre.json('letterCount') : -1;
  const d = http.post(`${BASE}/api/letters`, JSON.stringify({ milemapId: map }), { headers: H, tags: { name: 'W_DRAFT' } });
  if (d.status === 429) w429.add(1);
  if (d.status !== 200 && d.status !== 201) { wfail.add(1); return; }
  const id = d.json('letterId');
  const p = http.patch(`${BASE}/api/letters/${id}`, JSON.stringify({ content: '혼합 시험', envelopeDesign: 'SOCK', sigunguCode: '11440' }), { headers: H, tags: { name: 'W_PATCH' } });
  if (p.status === 429) w429.add(1);
  const sl = http.post(`${BASE}/api/letters/${id}/seal`, null, { tags: { name: 'W_SEAL' } });
  if (sl.status === 429) w429.add(1);
  if (sl.status !== 200) { wfail.add(1); return; }
  sealedOk.add(1);
  const v = http.get(`${BASE}/api/milemaps/${map}`, { tags: { name: 'W_VIEW' } });
  // 이 마일섬에는 지금 나만 쓰므로 봉인 직후 개수는 정확히 봉인 전 +1이어야 한다(옛 캐시면 봉인 전 값 그대로). 핀 letterId는 주인이 아니면 숨겨져 비교 불가
  const seen = v.status === 200 && n0 >= 0 && v.json('letterCount') === n0 + 1 && (v.json('pins') || []).length === n0 + 1;
  stale.add(!seen);
}
