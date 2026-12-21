import type { MapMarker } from './types'

/** 1평 = 3.3058㎡ */
export const PY = 3.3058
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

/** 비슷한 면적으로 보는 폭(㎡). 묶음에서 가장 작은 면적과의 차이가 이 값보다 작으면 같은 평형이다 */
export const SIMILAR_AREA = 1

/**
 * 전용면적이 비슷한 것끼리 묶는다 (84.9 · 84.93 · 84.99 → 한 묶음). 타입만 다른 같은 평형을 합치기 위한 것이다.
 * 작은 순으로 보면서 묶음의 가장 작은 면적과 1㎡ 미만으로 차이 나면 같은 묶음에 넣는다.
 * 가장 작은 면적만 기준으로 삼으므로 묶음이 사슬처럼 길어지지 않는다.
 */
export function groupAreas<T>(items: T[], areaOf: (item: T) => number): T[][] {
  const groups: T[][] = []
  let base = -Infinity
  ;[...items]
    .sort((a, b) => areaOf(a) - areaOf(b))
    .forEach((item) => {
      if (areaOf(item) - base < SIMILAR_AREA) groups[groups.length - 1].push(item)
      else {
        base = areaOf(item)
        groups.push([item])
      }
    })
  return groups
}

/**
 * 마커에 보여 줄 값: 평수 범위 안에서 거래가 가장 많은 평형(비슷한 면적을 묶은 것)과
 * 그 평형이 마지막으로 거래된 달의 평균 금액. 대표 면적은 묶음에서 거래가 가장 많은 면적이다.
 * 범위 안에 거래가 없으면 null.
 */
export function stat(marker: MapMarker, lo = 0, hi = PY_MAX): MarkerStat | null {
  let best: { area: number; deals: number; price: number } | null = null
  for (const group of groupAreas(marker.areaPrices, (a) => a.exclusiveArea)) {
    const main = group.reduce((x, y) => (y.dealCount > x.dealCount ? y : x))
    const py = pyOf(main.exclusiveArea)
    if (py < lo || (hi < PY_MAX && py > hi)) continue
    const deals = group.reduce((sum, a) => sum + a.dealCount, 0)
    if (best && deals <= best.deals) continue
    // 묶음에서 가장 최근 달에 거래된 면적들만 모아 거래 수로 가중 평균한다
    const month = group.reduce((m, a) => (a.lastYearMonth > m ? a.lastYearMonth : m), '')
    const last = group.filter((a) => a.lastYearMonth === month)
    const count = last.reduce((sum, a) => sum + a.lastDealCount, 0)
    best = { area: main.exclusiveArea, deals, price: last.reduce((sum, a) => sum + a.avgAmount * a.lastDealCount, 0) / count }
  }
  return best ? { area: best.area, price: Math.round(best.price / 100) * 100 } : null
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
