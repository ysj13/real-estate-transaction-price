// 부하 시험. 사용자 한 명이 지도를 열고, 옮기고, 건물을 눌러 보고, 검색하는 흐름을 여러 명이 동시에 되풀이한다.
// 호출 제한(nginx)을 거치지 않고 백엔드를 직접 불러 백엔드와 DB 가 버티는 한계를 잰다.
// 실행: docker compose --profile loadtest run --rm k6   (사용자 수는 환경 변수 PEAK_USERS, 지역 요약을 뺄 때는 REGION_SUMMARY=off)
import http from 'k6/http'
import { check, sleep } from 'k6'

const BASE = __ENV.BASE_URL || 'http://backend:18080'
const PEAK = Number(__ENV.PEAK_USERS || 100)
// 지역 요약을 부를지. off 로 두면 지역 요약을 빼고 나머지 조회만으로 한계를 잰다
const WITH_REGION_SUMMARY = (__ENV.REGION_SUMMARY || 'on') !== 'off'

export const options = {
  // 사용자 수를 단계마다 올리며 각 단계에서 1분씩 머문다
  stages: [
    { duration: '30s', target: Math.round(PEAK * 0.25) },
    { duration: '1m', target: Math.round(PEAK * 0.25) },
    { duration: '30s', target: Math.round(PEAK * 0.5) },
    { duration: '1m', target: Math.round(PEAK * 0.5) },
    { duration: '30s', target: PEAK },
    { duration: '1m', target: PEAK },
    { duration: '20s', target: 0 },
  ],
  // 주소 종류별로 응답 시간을 따로 보려고 꼬리표마다 기준을 적어 둔다 (기준을 넘어도 시험은 끝까지 돈다)
  thresholds: {
    http_req_failed: ['rate<0.01'],
    'http_req_duration{kind:markers}': ['p(95)<1000'],
    'http_req_duration{kind:building}': ['p(95)<500'],
    'http_req_duration{kind:search}': ['p(95)<1000'],
    'http_req_duration{kind:region}': ['p(95)<5000'],
  },
  summaryTrendStats: ['med', 'p(95)', 'max'],
}

const SEARCH_WORDS = ['래미안', '자이', '힐스테이트', '푸르지오', '아이파크', '대치', '역삼', '분당']
const HOUSING_TYPES = ['APT', 'APT', 'APT', 'APT,ROW,OFFI', 'OFFI']
const DEAL_KINDS = ['SALE', 'SALE', 'JEONSE']

function pick(list) {
  return list[Math.floor(Math.random() * list.length)]
}

function get(path, kind) {
  const response = http.get(`${BASE}${path}`, { tags: { kind } })
  check(response, { '200': (r) => r.status === 200 })
  return response
}

/** 수도권 안의 아무 곳이나 건물이 보이는 배율의 화면 범위. */
function randomBounds() {
  const south = 37.3 + Math.random() * 0.35
  const west = 126.75 + Math.random() * 0.4
  const span = pick([0.01, 0.02, 0.04])
  return `swLat=${south.toFixed(5)}&swLng=${west.toFixed(5)}&neLat=${(south + span).toFixed(5)}&neLng=${(west + span * 1.3).toFixed(5)}`
}

export default function () {
  const housingTypes = pick(HOUSING_TYPES)
  const dealKind = pick(DEAL_KINDS)

  // 처음 들어오면 넓은 배율의 지역 요약을 한 번 받는다 (화면은 받은 것을 계속 기억한다)
  if (WITH_REGION_SUMMARY) get(`/api/map/region-summaries?unit=SIGUNGU&housingTypes=${housingTypes}&dealKind=${dealKind}`, 'region')
  sleep(1 + Math.random() * 2)

  // 지도를 몇 번 옮기고, 가끔 건물을 눌러 본다
  for (let move = 0; move < 6; move++) {
    const markers = get(`/api/map/markers?${randomBounds()}&housingTypes=${housingTypes}&dealKind=${dealKind}`, 'markers')
    sleep(1 + Math.random() * 2)

    const list = markers.status === 200 ? markers.json() : []
    if (list.length > 0 && Math.random() < 0.5) {
      const id = pick(list).id
      get(`/api/buildings/${id}`, 'building')
      get(`/api/buildings/${id}/sales`, 'building')
      get(`/api/buildings/${id}/rents`, 'building')
      get(`/api/buildings/${id}/nearby`, 'building')
      get(`/api/map/buildings/${id}/boundary`, 'building')
      sleep(2 + Math.random() * 3)
    }
  }

  // 검색을 한 번 한다
  get(`/api/search?q=${encodeURIComponent(pick(SEARCH_WORDS))}&housingTypes=${housingTypes}`, 'search')
  sleep(1 + Math.random() * 2)
}
