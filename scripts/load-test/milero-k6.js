// 마일로 크리스마스 마일섬 부하 시험 (k6)
//
// 실행 예 (docs/load-test-2026-12-17.md 참고):
//   k6 run -e BASE=https://milero.kr -e CONFIRM_PROD=yes -e SCENARIO=seed -e LETTERS=1000 milero-k6.js
//   k6 run -e BASE=... -e SCENARIO=view     -e MAP=<milemapId> -e VUS=200 milero-k6.js
//   k6 run -e BASE=... -e SCENARIO=samewifi -e MAP=<milemapId> -e WRITERS=200 milero-k6.js
//
// 시나리오
//   seed     : 마일섬 1개를 만들고 익명 방문자 LETTERS명이 편지를 1통씩 봉인한다. 끝에 milemapId를 출력한다.
//   view     : 핀이 많은 마일섬을 VUS명이 동시에 조회한다 (GET /api/milemaps/{id}). 응답 크기와 p95를 본다.
//   samewifi : 같은 IP에서 WRITERS명이 동시에 편지를 쓴다 (1.5초마다 자동 저장 PATCH).
//              25% → 50% → 100% 로 단계적으로 올리고 HOLD 동안 유지한다. 단계 경계 시각을 Grafana와 맞춰 본다.
//
// 환경변수
//   BASE          대상 주소 (기본 http://localhost:8080)
//   CONFIRM_PROD  BASE가 milero.kr 또는 운영 고정 IP(13.124.26.141)이면 반드시 yes (실수로 운영에 쏘는 것을 막는 안전장치)
//   SCENARIO      seed | view | samewifi
//   MAP           view · samewifi 대상 milemapId
//   LETTERS       seed가 봉인할 편지 수 (기본 1000)
//   VUS           view 동시 사용자 (기본 200)
//   WRITERS       samewifi 동시 작성자 (기본 5)
//   HOLD          samewifi 최대 부하 유지 시간 (기본 3m)
//   EXPECT_429    1이면 429가 나와도 threshold 실패로 보지 않는다 (한도 초과 확인용)
//   TEST_TAG      결과 파일 이름에 붙일 이름 (기본 시나리오 이름)
//
// 자동 중단: 에러율이 5%를 넘는 상태가 1분 이어지면 k6가 스스로 멈춘다 (운영 보호).
//
// 주의
//   - seed · samewifi는 쓰기 요청이 많다. WriteRateLimitFilter가 IP당 분당 120회로 막으므로
//     운영 시험 때는 RATE_LIMIT_WRITES_PER_MINUTE를 크게 올린 상태여야 한다.
//   - 마일섬 만들기는 12/1~12/24 KST에만 된다(SEASON_CLOSED).
//   - 자정 동시 개봉(POST /api/letters/{id}/open)은 서버 시각이 12/25 이후여야 해서 돌릴 수 없다.
//   - 시험 데이터는 마일섬 이름 '부하시험' 으로 남는다. 같은 폴더의 cleanup.sql로 지운다.

import http from 'k6/http';
import { check, sleep } from 'k6';
import { Counter, Trend } from 'k6/metrics';

const BASE = __ENV.BASE || 'http://localhost:8080';
const SCENARIO = __ENV.SCENARIO || 'view';
const LETTERS = Number(__ENV.LETTERS || 1000);
const VUS = Number(__ENV.VUS || 200);
const WRITERS = Number(__ENV.WRITERS || 5);
const HOLD = __ENV.HOLD || '3m';
const EXPECT_429 = __ENV.EXPECT_429 === '1';
const TEST_TAG = __ENV.TEST_TAG || SCENARIO;
const SIGUNGU = ['11440', '26350', '27110', '30110', '31110', '41135', '47111', '48121', '50110'];
const JSON_HEADERS = { 'Content-Type': 'application/json' };

// URL에 id가 들어가면 요청마다 다른 태그가 생겨 k6 메모리를 먹는다. name 태그로 한 묶음으로 센다.
const T_SESSION = { name: 'POST_sessions' };
const T_DRAFT = { name: 'POST_letters' };
const T_PATCH = { name: 'PATCH_letter' };
const T_SEAL = { name: 'POST_seal' };
const T_MAP = { name: 'GET_milemap' };

const status429 = new Counter('status_429');
const sealedOk = new Counter('sealed_ok');
const mapBytes = new Trend('milemap_response_bytes');

const abortOnErrors = [
  'rate<0.01',
  { threshold: 'rate<0.05', abortOnFail: true, delayAbortEval: '1m' },
];

export const options = (() => {
  if (SCENARIO === 'seed') {
    return {
      scenarios: { seed: { executor: 'shared-iterations', vus: Math.min(20, LETTERS), iterations: LETTERS, maxDuration: '30m' } },
      thresholds: {
        http_req_failed: abortOnErrors,
        sealed_ok: [`count>=${LETTERS}`],
        'http_req_duration{name:PATCH_letter}': ['p(95)<500'],
      },
    };
  }
  if (SCENARIO === 'samewifi') {
    const at = (p) => Math.max(1, Math.round(WRITERS * p));
    return {
      scenarios: {
        samewifi: {
          executor: 'ramping-vus',
          startVUs: 0,
          stages: [
            { duration: '30s', target: at(0.25) },
            { duration: '1m', target: at(0.5) },
            { duration: '1m', target: at(1) },
            { duration: HOLD, target: at(1) },
            { duration: '30s', target: 0 },
          ],
          gracefulRampDown: '60s',
        },
      },
      thresholds: {
        http_req_failed: abortOnErrors,
        'http_req_duration{name:PATCH_letter}': ['p(95)<500'],
        ...(EXPECT_429 ? {} : { status_429: ['count==0'] }),
      },
    };
  }
  return {
    scenarios: {
      view: {
        executor: 'ramping-vus',
        stages: [
          { duration: '30s', target: VUS },
          { duration: '2m', target: VUS },
          { duration: '30s', target: 0 },
        ],
      },
    },
    thresholds: {
      http_req_failed: abortOnErrors,
      'http_req_duration{name:GET_milemap}': ['p(95)<1000'],
    },
  };
})();

// 각 VU는 자기 쿠키 저장소를 가진다 = 사람 한 명
function newSession() {
  const res = http.post(`${BASE}/api/sessions`, null, { tags: T_SESSION });
  check(res, { 'session 200/201': (r) => r.status === 200 || r.status === 201 });
}

function writeAndSeal(mapId, content) {
  const draft = http.post(`${BASE}/api/letters`, JSON.stringify({ milemapId: mapId }), { headers: JSON_HEADERS, tags: T_DRAFT });
  if (draft.status === 429) status429.add(1);
  if (!check(draft, { 'draft 200/201': (r) => r.status === 200 || r.status === 201 })) return null;
  const id = draft.json('letterId');
  const patch = http.patch(`${BASE}/api/letters/${id}`, JSON.stringify({
    content, envelopeDesign: 'SOCK', sigunguCode: SIGUNGU[Math.floor(Math.random() * SIGUNGU.length)],
  }), { headers: JSON_HEADERS, tags: T_PATCH });
  if (patch.status === 429) status429.add(1);
  check(patch, { 'patch 204': (r) => r.status === 204 });
  return id;
}

export function setup() {
  if (BASE.match(/milero\.kr|13\.124\.26\.141/) && __ENV.CONFIRM_PROD !== 'yes') {
    throw new Error('운영(milero.kr)에 쏘려면 -e CONFIRM_PROD=yes 가 필요합니다 (시험용 한도 상향이 끝난 뒤에만)');
  }
  if (SCENARIO !== 'seed') {
    if (!__ENV.MAP) throw new Error('MAP=<milemapId> 가 필요합니다');
    return { mapId: __ENV.MAP };
  }
  newSession();
  const res = http.post(`${BASE}/api/milemaps`, JSON.stringify({ name: '부하시험', sigunguCode: '11440' }), { headers: JSON_HEADERS });
  if (res.status !== 201) throw new Error(`마일섬 만들기 실패: ${res.status} ${res.body}`);
  console.log(`milemapId=${res.json('milemapId')}`);
  return { mapId: res.json('milemapId') };
}

export default function (data) {
  if (SCENARIO === 'seed') {
    newSession();
    const id = writeAndSeal(data.mapId, `부하 시험 편지 ${__VU}-${__ITER}`);
    if (id) {
      const seal = http.post(`${BASE}/api/letters/${id}/seal`, null, { tags: T_SEAL });
      if (check(seal, { 'seal 200': (r) => r.status === 200 })) sealedOk.add(1);
    }
    http.cookieJar().clear(BASE); // 다음 반복은 다른 사람
    return;
  }

  if (SCENARIO === 'samewifi') {
    // 한 사람이 편지를 쓰는 약 1분: 1.5초마다 자동 저장 40번
    newSession();
    const res = http.post(`${BASE}/api/letters`, JSON.stringify({ milemapId: data.mapId }), { headers: JSON_HEADERS, tags: T_DRAFT });
    if (res.status === 429) { status429.add(1); sleep(1.5); return; }
    if (res.status !== 200 && res.status !== 201) { sleep(1.5); return; }
    const id = res.json('letterId');
    for (let i = 0; i < 40; i++) {
      const p = http.patch(`${BASE}/api/letters/${id}`, JSON.stringify({ content: `쓰는 중 ${i}` }), { headers: JSON_HEADERS, tags: T_PATCH });
      if (p.status === 429) status429.add(1);
      sleep(1.5);
    }
    return;
  }

  // view
  const res = http.get(`${BASE}/api/milemaps/${data.mapId}`, { tags: T_MAP });
  mapBytes.add(res.body ? res.body.length : 0);
  check(res, { 'map 200': (r) => r.status === 200 });
  sleep(Number(__ENV.THINK || 1)); // 생각 시간(초). 처리량 상한을 재려면 -e THINK=0
}

// ---- 결과 요약: 이슈 댓글에 그대로 붙일 Markdown + 원본 JSON ----
const val = (m) => (m ? (m.values || m) : {});
const fmt = (n, d = 0) => (typeof n === 'number' && isFinite(n) ? n.toFixed(d) : '-');
function thresholdLines(data) {
  const out = [];
  for (const [name, m] of Object.entries(data.metrics || {})) {
    for (const [expr, t] of Object.entries(m.thresholds || {})) {
      const ok = typeof t === 'boolean' ? !t : t && t.ok; // 구버전: true = 실패 / 신버전: {ok}
      out.push(`| \`${name}\` | \`${expr}\` | ${ok ? '통과' : '**실패**'} |`);
    }
  }
  return out;
}

export function handleSummary(data) {
  const m = data.metrics || {};
  const dur = val(m.http_req_duration);
  const patch = val(m['http_req_duration{name:PATCH_letter}']);
  const map = val(m['http_req_duration{name:GET_milemap}']);
  const reqs = val(m.http_reqs);
  const failed = val(m.http_req_failed);
  const bytes = val(m.milemap_response_bytes);
  const lines = [
    `### 부하 시험 결과: ${TEST_TAG}`,
    '',
    `- 대상: ${BASE} · 시나리오: ${SCENARIO} · LETTERS=${LETTERS} VUS=${VUS} WRITERS=${WRITERS} HOLD=${HOLD}`,
    `- 시험 시간: ${fmt((data.state && data.state.testRunDurationMs) / 1000)}초 · 요청 ${fmt(reqs.count)}건 (${fmt(reqs.rate, 1)} rps)`,
    `- 실패율(4xx·5xx 포함): ${fmt((failed.rate || 0) * 100, 2)}% · 429: ${fmt(val(m.status_429).count)}건 · 봉인 성공: ${fmt(val(m.sealed_ok).count)}건`,
    '',
    '| 구간 | p50 | p95 | p99 | max (ms) |',
    '| --- | --- | --- | --- | --- |',
    `| 전체 | ${fmt(dur.med)} | ${fmt(dur['p(95)'])} | ${fmt(dur['p(99)'])} | ${fmt(dur.max)} |`,
    `| PATCH 자동 저장 | ${fmt(patch.med)} | ${fmt(patch['p(95)'])} | ${fmt(patch['p(99)'])} | ${fmt(patch.max)} |`,
    `| GET 마일섬 | ${fmt(map.med)} | ${fmt(map['p(95)'])} | ${fmt(map['p(99)'])} | ${fmt(map.max)} |`,
    '',
    `- 마일섬 응답 크기(바이트): 평균 ${fmt(bytes.avg)} · 최대 ${fmt(bytes.max)}`,
    '',
    '| 지표 | 기준 | 결과 |',
    '| --- | --- | --- |',
    ...thresholdLines(data),
    '',
    '> 같은 시간대 Grafana 지표(Hikari active·pending, CPU·메모리, 컨테이너 재시작, PostgreSQL 커넥션)는 따로 붙인다.',
  ];
  return {
    [`summary-${TEST_TAG}.md`]: lines.join('\n') + '\n',
    [`summary-${TEST_TAG}.json`]: JSON.stringify(data, null, 2),
    stdout: lines.join('\n') + '\n',
  };
}
