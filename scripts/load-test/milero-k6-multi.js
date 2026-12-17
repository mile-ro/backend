// 마일섬 여러 개 × 편지 여러 통 시험 (운영 시험 보조)
//   seed: k6 run -e BASE=https://milero.kr -e CONFIRM_PROD=yes -e MODE=seed -e MAPS=200 -e PER_MAP=5 milero-k6-multi.js
//         → 'MAPID <uuid>' 줄을 마일섬마다 출력한다 (grep으로 모아서 JSON 배열 파일을 만든다)
//   view: k6 run ... -e MODE=view -e FILE=maps.json -e VUS=200 milero-k6-multi.js
//         → VUS명이 파일의 마일섬을 무작위로 골라 조회한다 (3분)
import http from 'k6/http';
import { check } from 'k6';
import { Counter, Trend } from 'k6/metrics';

const BASE = __ENV.BASE || 'http://localhost:8080';
const MODE = __ENV.MODE || 'view';
const MAPS = Number(__ENV.MAPS || 200);
const PER_MAP = Number(__ENV.PER_MAP || 5);
const VUS = Number(__ENV.VUS || 200);
const SIGUNGU = ['11440', '26350', '27110', '30110', '31110', '41135', '47111', '48121', '50110'];
const JSON_HEADERS = { 'Content-Type': 'application/json' };
const ids = MODE === 'view' ? JSON.parse(open(__ENV.FILE)) : [];

const sealedOk = new Counter('sealed_ok');
const mapBytes = new Trend('milemap_response_bytes');

export const options = MODE === 'seed'
  ? {
      scenarios: { seed: { executor: 'shared-iterations', vus: Math.min(20, MAPS), iterations: MAPS, maxDuration: '30m' } },
      thresholds: { http_req_failed: [{ threshold: 'rate<0.05', abortOnFail: true, delayAbortEval: '30s' }], sealed_ok: [`count>=${MAPS * PER_MAP}`] },
    }
  : {
      scenarios: { view: { executor: 'ramping-vus', stages: [
        { duration: '30s', target: VUS }, { duration: '2m', target: VUS }, { duration: '30s', target: 0 } ] } },
      thresholds: {
        http_req_failed: [{ threshold: 'rate<0.05', abortOnFail: true, delayAbortEval: '1m' }],
        'http_req_duration{name:GET_milemap}': ['p(95)<1000'],
      },
    };

function newSession() {
  const res = http.post(`${BASE}/api/sessions`, null, { tags: { name: 'POST_sessions' } });
  check(res, { 'session ok': (r) => r.status === 200 || r.status === 201 });
}

export function setup() {
  if (BASE.match(/milero\.kr|13\.124\.26\.141/) && __ENV.CONFIRM_PROD !== 'yes') throw new Error('운영에는 -e CONFIRM_PROD=yes 필요');
}

export default function () {
  if (MODE === 'seed') {
    newSession();
    const m = http.post(`${BASE}/api/milemaps`, JSON.stringify({ name: '부하시험', sigunguCode: '11440' }), { headers: JSON_HEADERS });
    if (m.status !== 201) return;
    const mapId = m.json('milemapId');
    console.log(`MAPID ${mapId}`);
    for (let i = 0; i < PER_MAP; i++) {
      http.cookieJar().clear(BASE);
      newSession();
      const d = http.post(`${BASE}/api/letters`, JSON.stringify({ milemapId: mapId }), { headers: JSON_HEADERS, tags: { name: 'POST_letters' } });
      if (d.status !== 200 && d.status !== 201) continue;
      const id = d.json('letterId');
      http.patch(`${BASE}/api/letters/${id}`, JSON.stringify({
        content: `부하 ${__VU}-${__ITER}-${i}`, envelopeDesign: 'SOCK', sigunguCode: SIGUNGU[Math.floor(Math.random() * SIGUNGU.length)],
      }), { headers: JSON_HEADERS, tags: { name: 'PATCH_letter' } });
      const s = http.post(`${BASE}/api/letters/${id}/seal`, null, { tags: { name: 'POST_seal' } });
      if (check(s, { 'seal 200': (r) => r.status === 200 })) sealedOk.add(1);
    }
    http.cookieJar().clear(BASE);
    return;
  }
  const id = ids[Math.floor(Math.random() * ids.length)];
  const res = http.get(`${BASE}/api/milemaps/${id}`, { tags: { name: 'GET_milemap' } });
  check(res, { 'view 200': (r) => r.status === 200 });
  mapBytes.add(res.body ? res.body.length : 0);
}
