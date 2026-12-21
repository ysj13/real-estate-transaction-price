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

/**
 * 실제 거리로 가까운 항목끼리 묶는다. 앞에 있는 항목부터 묶음의 중심이 되고, 뒤 항목은 중심에서
 * meters 안에 있는 첫 묶음에 들어간다. 중심과의 거리만 보므로 묶음이 사슬처럼 이어지지 않는다.
 * 짧은 거리만 견주므로 위도 1도·경도 1도의 거리로 평면에 펴서 잰다 (수도권 범위에서 오차 1% 미만).
 */
export function bundleByDistance<T>(items: T[], positionOf: (item: T) => { latitude: number; longitude: number }, meters: number): T[][] {
  const lngMeters = 111320 * Math.cos((37.5 * Math.PI) / 180)
  const bundles: { x: number; y: number; members: T[] }[] = []
  items.forEach((item) => {
    const { latitude, longitude } = positionOf(item)
    const x = longitude * lngMeters
    const y = latitude * 110940
    const near = bundles.find((b) => Math.hypot(x - b.x, y - b.y) <= meters)
    if (near) near.members.push(item)
    else bundles.push({ x, y, members: [item] })
  })
  return bundles.map((b) => b.members)
}
