import type { MapMarker } from './types'

/** 1평 = 3.3058㎡ */
const PY = 3.3058
/** 평수 필터 눈금의 끝. 이 값은 "60평 이상"을 뜻한다 */
export const PY_MAX = 60

/**
 * 전용면적(㎡)을 흔히 말하는 평형으로 어림한다.
 * "34평"은 공급면적 기준인데 지금 DB에는 공급면적이 없어서 전용면적 × 1.32 로 추정한다.
 * 공급면적 데이터가 들어오면 이 함수만 바꾸면 된다.
 */
export function pyOf(area: number): number {
  return Math.round((area * 1.32) / PY)
}

export interface MarkerStat {
  area: number
  /** 만원, 100만원 단위 반올림 */
  price: number
}

/**
 * 마커에 보여 줄 값: 평수 범위 안에서 거래가 가장 많은 전용면적(대표 평형)과
 * 그 면적이 마지막으로 거래된 달의 평균 금액. 범위 안에 거래가 없으면 null.
 */
export function stat(marker: MapMarker, lo = 0, hi = PY_MAX): MarkerStat | null {
  let best: MapMarker['areaPrices'][number] | null = null
  for (const a of marker.areaPrices) {
    const py = pyOf(a.exclusiveArea)
    if (py < lo || (hi < PY_MAX && py > hi)) continue
    if (!best || a.dealCount > best.dealCount) best = a
  }
  return best ? { area: best.exclusiveArea, price: Math.round(best.avgAmount / 100) * 100 } : null
}

/** '12.5억' 처럼 짧게 */
export function wonShort(manwon: number): string {
  return `${Number((manwon / 10000).toFixed(1))}억`
}

export function escapeHtml(text: string): string {
  return text.replace(/[&<>"']/g, (c) => `&#${c.charCodeAt(0)};`)
}

/** 점들을 감싸는 볼록 껍질 (Andrew monotone chain). 점은 [x, y] */
export function hull(points: [number, number][]): [number, number][] {
  const pts = [...points].sort((a, b) => a[0] - b[0] || a[1] - b[1])
  const cross = (o: number[], a: number[], b: number[]) => (a[0] - o[0]) * (b[1] - o[1]) - (a[1] - o[1]) * (b[0] - o[0])
  const half = (list: [number, number][]) => {
    const h: [number, number][] = []
    list.forEach((p) => {
      while (h.length >= 2 && cross(h[h.length - 2], h[h.length - 1], p) <= 0) h.pop()
      h.push(p)
    })
    h.pop()
    return h
  }
  return [...half(pts), ...half([...pts].reverse())]
}

export interface BundleMember {
  marker: MapMarker
  stat: MarkerStat
}
/** 한 마커로 그려지는 단지들. members[0] 이 대표 단지(세대수가 가장 큰 단지)이고 마커도 그 자리에 놓인다 */
export interface Bundle {
  members: BundleMember[]
}

/** 가격 마커가 차지하는 화면 크기(px). 꼬리 끝이 좌표에 오므로 위쪽으로 치우쳐 있다 */
const MARKER_BOX = { halfWidth: 35, top: 62, bottom: 4 }

/**
 * 카카오맵 배율(level)에서 화면 1px 이 나타내는 거리(m). level 1 이 가장 확대한 것이고 한 단계마다 두 배가 된다.
 */
export function metersPerPixel(level: number): number {
  return 0.25 * 2 ** (level - 1)
}

/**
 * 위경도를 그 배율의 화면 좌표(px)로 어림한다. 마커끼리 겹치는지 볼 때만 쓰므로
 * 지도 투영을 그대로 따르지 않고, 위도 1도·경도 1도의 거리를 써서 평면으로 편다 (수도권 범위에서 오차 1% 미만).
 */
function pixelOf(lat: number, lng: number, level: number): { x: number; y: number } {
  const scale = metersPerPixel(level)
  return { x: (lng * 111320 * Math.cos((37.5 * Math.PI) / 180)) / scale, y: (-lat * 110940) / scale }
}

/**
 * 배율별 묶음을 한 번에 만든다. 가장 확대한 배율(minLevel)에서 시작해 한 단계씩 축소하면서,
 * 바로 앞 단계의 묶음끼리만 합친다. 그래서 확대하면 묶음이 쪼개지기만 하고 축소하면 합쳐지기만 하며,
 * 단지가 다른 묶음으로 옮겨 가지 않는다. 대표 단지도 합쳐진 묶음 중 세대수가 가장 큰 쪽의 대표가 그대로 이어받는다.
 * 화면 위치(이동)나 선택한 단지와는 상관없이 배율과 필터만으로 결정된다.
 */
export function buildBundleLevels(items: BundleMember[], minLevel: number, maxLevel: number): Map<number, Bundle[]> {
  const byRank = (a: BundleMember, b: BundleMember) =>
    (b.marker.householdCount ?? 0) - (a.marker.householdCount ?? 0) || a.marker.id - b.marker.id
  let current: Bundle[] = [...items].sort(byRank).map((member) => ({ members: [member] }))
  const levels = new Map<number, Bundle[]>()
  for (let level = minLevel; level <= maxLevel; level++) {
    const placed: { members: BundleMember[]; x: number; y: number }[] = []
    // current 는 대표 단지의 세대수 순서라, 큰 단지의 마커가 먼저 자리를 잡는다
    current.forEach((bundle) => {
      const host = bundle.members[0].marker
      const { x, y } = pixelOf(host.latitude, host.longitude, level)
      const overlapped = placed.filter(
        (o) =>
          Math.abs(x - o.x) < MARKER_BOX.halfWidth * 2 && Math.abs(y - o.y) < MARKER_BOX.top - MARKER_BOX.bottom,
      )
      // 겹치는 마커 중 가장 가까운 것에 통째로 합친다
      const target = overlapped.sort((a, b) => Math.hypot(x - a.x, y - a.y) - Math.hypot(x - b.x, y - b.y))[0]
      if (target) target.members.push(...bundle.members)
      else placed.push({ members: [...bundle.members], x, y })
    })
    current = placed.map((p) => ({ members: p.members.sort(byRank) }))
    levels.set(level, current)
  }
  return levels
}
