import { roundToMillion, wonCompact, wonShort } from './format'
import type { DealKind, HousingType, MapMarker, MarkerArea, MarkerMonthlyRent } from './types'

/** 1평 = 3.3058㎡ */
const PY = 3.3058

/**
 * 흔히 말하는 평형("34평")을 낸다. 평형은 공급면적 기준이다.
 * 공급면적을 알면(대장의 평형) 그것으로, 모르면(대장에 없는 건물, 지역 요약) 전용면적 × 1.32 로 어림한다.
 */
export function pyOf(exclusiveArea: number, supplyArea?: number | null): number {
  return Math.round((supplyArea ?? exclusiveArea * 1.32) / PY)
}

/** 거래 유형과 이름, 마커에 붙이는 한 글자. 이 순서로 필터에 놓고, 마커에 적을 값도 이 순서로 고른다 */
export const DEAL_KINDS: { kind: DealKind; label: string; short: string }[] = [
  { kind: 'SALE', label: '매매', short: '매' },
  { kind: 'JEONSE', label: '전세', short: '전' },
  { kind: 'MONTHLY_RENT', label: '월세', short: '월' },
]

/** 범위를 고르는 필터: 평수, 매매가, 전세 보증금, 월세 보증금, 월세 */
export type RangeKey = 'PY' | 'SALE' | 'JEONSE' | 'RENT_DEPOSIT' | 'RENT_MONTHLY'
/** 고른 범위. 눈금(steps)의 몇 번째부터 몇 번째까지인지로 적는다 */
export type Range = [number, number]

interface RangeSpec {
  title: string
  /** 눈금의 값. 간격이 고르지 않아도 된다. 맨 끝 눈금은 "그 이상"을 뜻한다 */
  steps: number[]
  text: (value: number) => string
  /** 막대 아래에 값을 적어 둘 눈금들 (몇 번째인지) */
  ticks: number[]
  /** 범위의 위쪽 끝을 포함하지 않는다 (평수 30~40 은 30평부터 39평까지). 이유: "30평대"를 고르면 40평이 딸려 오지 않아야 한다 */
  open?: boolean
}
const EOK = 10000
export const RANGES: Record<RangeKey, RangeSpec> = {
  PY: { title: '평수', steps: [0, 5, 10, 15, 20, 25, 30, 35, 40, 45, 50, 55, 60], text: (v) => `${v}평`, ticks: [2, 4, 6, 8, 10, 12], open: true },
  SALE: { title: '매매가', steps: [0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 12, 15, 20, 25, 30, 40].map((v) => v * EOK), text: wonCompact, ticks: [0, 5, 10, 13, 16] },
  JEONSE: { title: '전세 보증금', steps: [0, 0.5, 1, 1.5, 2, 2.5, 3, 4, 5, 6, 7, 8, 10, 12, 15, 20].map((v) => v * EOK), text: wonCompact, ticks: [0, 4, 8, 12, 15] },
  RENT_DEPOSIT: { title: '월세 보증금', steps: [0, 500, 1000, 2000, 3000, 5000, 7000, 10000, 20000, 30000, 50000], text: wonCompact, ticks: [0, 2, 5, 7, 10] },
  RENT_MONTHLY: { title: '월세', steps: [0, 20, 40, 60, 80, 100, 120, 150, 200, 250, 300], text: wonCompact, ticks: [0, 3, 5, 8, 10] },
}
const lastStep = (key: RangeKey) => RANGES[key].steps.length - 1
/** 범위가 좁혀져 있는가. 눈금의 양 끝이면 조건이 걸리지 않은 것이다 */
export const isNarrowed = (key: RangeKey, [lo, hi]: Range) => lo > 0 || hi < lastStep(key)
/** 값이 고른 범위 안인가 */
function within(key: RangeKey, [lo, hi]: Range, value: number): boolean {
  const { steps, open } = RANGES[key]
  return value >= steps[lo] && (hi === lastStep(key) || (open ? value < steps[hi] : value <= steps[hi]))
}
/** 고른 범위를 글로 (전체, 5억 이하, 10억 이상, 5억~10억, 30~39평) */
export function rangeText(key: RangeKey, range: Range): string {
  const { steps, text, open } = RANGES[key]
  const [lo, hi] = range
  if (!isNarrowed(key, range)) return '전체'
  if (lo === 0) return `${text(steps[hi])} ${open ? '미만' : '이하'}`
  if (hi === lastStep(key)) return `${text(steps[lo])} 이상`
  return open ? `${steps[lo]}~${text(steps[hi] - 1)}` : `${text(steps[lo])}~${text(steps[hi])}`
}

/** 한 거래 유형의 값. 매매는 거래금액, 전세·월세는 보증금이 amount 다 (만원) */
export interface DealValue {
  amount: number
  /** 월세 (만원). 월세에만 있다 */
  monthlyRent?: number
}
/** 거래 유형마다 고르는 가격 범위와, 그 유형의 값에서 견줄 금액을 꺼내는 법 */
const PRICE_RANGES: Record<DealKind, [RangeKey, (value: DealValue) => number][]> = {
  SALE: [['SALE', (v) => v.amount]],
  JEONSE: [['JEONSE', (v) => v.amount]],
  MONTHLY_RENT: [
    ['RENT_DEPOSIT', (v) => v.amount],
    ['RENT_MONTHLY', (v) => v.monthlyRent ?? 0],
  ],
}
/** 그 거래 유형들이 가진 가격 범위 */
export const priceRangeKeys = (dealKinds: DealKind[]): RangeKey[] => dealKinds.flatMap((kind) => PRICE_RANGES[kind].map(([key]) => key))

/** 지도 필터에서 고른 것. 주거 형태와 거래 유형은 하나 이상이고 정해진 순서로 둔다 (같은 조합이면 같은 조회가 된다) */
export interface MapFilter {
  housingTypes: HousingType[]
  dealKinds: DealKind[]
  /** 가격 범위는 거래 유형을 껐다 켜도 남는다. 고르지 않은 유형의 범위는 쓰지 않는다 */
  ranges: Record<RangeKey, Range>
}
export const fullRanges = () => Object.fromEntries((Object.keys(RANGES) as RangeKey[]).map((key) => [key, [0, lastStep(key)]])) as Record<RangeKey, Range>
/** 처음 골라 두는 것: 아파트, 매매, 범위는 모두 전체 */
export const DEFAULT_FILTER: MapFilter = { housingTypes: ['APT'], dealKinds: ['SALE'], ranges: fullRanges() }
/** 평수나, 고른 거래 유형의 가격에 조건이 걸려 있는가 */
export const isRangeFiltered = (filter: MapFilter) => (['PY', ...priceRangeKeys(filter.dealKinds)] as RangeKey[]).some((key) => isNarrowed(key, filter.ranges[key]))

/** 지도에 그리는 단지 하나: 건물 정보와, 거래 유형마다 따로 받은 전용면적별 요약을 건물 번호로 합친 것. 받지 않은 유형과 거래가 없는 유형은 빈 목록 */
export interface DealMarker extends Omit<MapMarker, 'areaPrices' | 'monthlyRents'> {
  deals: { SALE: MarkerArea[]; JEONSE: MarkerArea[]; MONTHLY_RENT: MarkerMonthlyRent[] }
}
const noDeals = (): DealMarker['deals'] => ({ SALE: [], JEONSE: [], MONTHLY_RENT: [] })
/** 거래가 없는 단지의 마커 */
export const undealtMarker = (building: Omit<DealMarker, 'deals'>): DealMarker => ({ ...building, deals: noDeals() })

/** 거래 유형마다 받은 마커 목록을 건물 번호로 합친다. 어느 한 유형에라도 나온 건물은 모두 남는다 */
export function mergeMarkers(lists: { dealKind: DealKind; markers: MapMarker[] }[]): DealMarker[] {
  const byId = new Map<number, DealMarker>()
  lists.forEach(({ dealKind, markers }) =>
    markers.forEach(({ areaPrices, monthlyRents, ...building }) => {
      const merged = byId.get(building.id) ?? undealtMarker(building)
      if (dealKind === 'MONTHLY_RENT') merged.deals.MONTHLY_RENT = monthlyRents
      else merged.deals[dealKind] = areaPrices
      byId.set(building.id, merged)
    }),
  )
  return [...byId.values()]
}

/** 마커에 보여 줄 값: 대표 평형과, 그 평형의 거래 유형별 값. 그 평형에 거래가 없는 유형은 values 에 없다 */
export interface MarkerStat {
  /** 대표 전용면적 ㎡. 평형(비슷한 면적 묶음)에서 거래가 가장 많은 면적이다 */
  area: number
  py: number
  values: Partial<Record<DealKind, DealValue>>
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

/** 세어 보아 가장 많은 것. 같으면 앞의 것 */
const most = <T>(items: T[], countOf: (item: T) => number): T => items.reduce((x, y) => (countOf(y) > countOf(x) ? y : x))

/**
 * 평형(비슷한 면적 묶음, 작은 순)의 평수. 마커와 패널이 같이 써서 같은 평형이면 같은 평수가 나온다.
 * types 는 묶음의 면적과 1㎡ 미만으로 다른 대장의 평형들(작은 순)이다. 공급면적이 있고 세대가 가장 많은 것으로 내고, 없으면 전용면적으로 어림한다.
 * 마커는 백엔드가 면적마다 하나씩 골라 붙여 준다 (MapPriceRepository.AREA_TYPE_JOIN). 고르는 규칙이 여기와 같아야 한다
 */
export function pyOfTypes(areas: number[], types: { supplyArea: number | null; householdCount: number | null }[]): number {
  const known = types.filter((type) => type.supplyArea != null)
  return pyOf(areas[0], known.length ? most(known, (type) => type.householdCount ?? 0).supplyArea : null)
}

/** 거래가 가장 많은 평형의 대표 면적. 마커가 대표 평형을 고르는 규칙(stat)과 같다. 거래가 없으면 null */
export function mostDealtArea(deals: { exclusiveArea: number }[]): number | null {
  if (!deals.length) return null
  const dealsByArea = new Map<number, number>()
  deals.forEach(({ exclusiveArea }) => dealsByArea.set(exclusiveArea, (dealsByArea.get(exclusiveArea) ?? 0) + 1))
  const dealsOf = (area: number) => dealsByArea.get(area)!
  const group = most(
    groupAreas([...dealsByArea.keys()], (a) => a),
    (areas) => areas.reduce((sum, a) => sum + dealsOf(a), 0),
  )
  return most(group, dealsOf)
}

/**
 * 단지를 열 때 보여 줄 거래 유형: 지도에서 고른 유형 중 여는 평형에 거래가 있는 첫 번째. 마커에 적힌 값의 유형(headline)과 같다.
 * 그 평형의 거래가 없으면 단지에 거래가 있는 첫 번째, 그것도 없으면 고른 첫 번째다.
 * 유형마다 거래를 따로 받으므로, 앞의 유형에 거래가 없고 다음 유형을 아직 받지 못했으면(undefined) 그 유형을 돌려준다. 다 받으면 자리를 찾는다
 */
export function openingKind(dealKinds: DealKind[], dealsOf: Record<DealKind, { exclusiveArea: number }[] | undefined>, area: number | null): DealKind {
  const dealtInArea = (kind: DealKind) => dealsOf[kind]?.some((d) => area != null && Math.abs(d.exclusiveArea - area) < SIMILAR_AREA) ?? true
  return dealKinds.find(dealtInArea) ?? dealKinds.find((kind) => dealsOf[kind]?.length) ?? dealKinds[0]
}

/** 매매·전세의 값: 평형에서 가장 최근 달에 거래된 면적들만 모아 거래 수로 가중 평균한다 (100만원 단위 반올림) */
function monthAverage(areas: MarkerArea[]): DealValue {
  const month = areas.reduce((m, a) => (a.lastYearMonth > m ? a.lastYearMonth : m), '')
  const last = areas.filter((a) => a.lastYearMonth === month)
  const count = last.reduce((sum, a) => sum + a.lastDealCount, 0)
  return { amount: roundToMillion(last.reduce((sum, a) => sum + a.avgAmount * a.lastDealCount, 0) / count) }
}
/** 월세의 값: 평형에서 가장 최근 계약 한 건 */
function latestRent(areas: MarkerMonthlyRent[]): DealValue {
  const latest = areas.reduce((x, y) => (y.dealDate > x.dealDate ? y : x))
  return { amount: latest.deposit, monthlyRent: latest.monthlyRent }
}

/**
 * 마커에 보여 줄 값을 낸다. 평형(비슷한 면적을 묶은 것)마다 그 거래 유형들의 값을 내고, 조건에 맞는 평형 중 거래 수(유형들의 합)가 가장 많은 것을 대표로 고른다.
 * 조건에 맞는 평형: 평수가 범위 안이고, 가격 범위를 좁힌 유형은 모두 그 평형에 거래가 있으며 값이 범위 안이다.
 * 마커에 적히는 값으로 거르므로 보이는 숫자가 곧 걸러진 기준이다. ranges 를 주지 않으면 조건 없이 고른다.
 * 그 거래 유형들의 거래가 없거나 맞는 평형이 없으면 null.
 */
export function stat(marker: DealMarker, dealKinds: DealKind[], ranges?: MapFilter['ranges']): MarkerStat | null {
  /** 전용면적마다의 요약 한 줄. 대장의 평형을 읽는 데만 쓰고, 평형은 어느 거래 유형의 줄에나 같게 붙어 온다 */
  const byArea = new Map(dealKinds.flatMap((kind) => marker.deals[kind].map((a) => [a.exclusiveArea, a] as const)))
  let best: (MarkerStat & { deals: number }) | null = null
  for (const group of groupAreas([...byArea.keys()], (a) => a)) {
    const values: MarkerStat['values'] = {}
    const dealsByArea = new Map<number, number>()
    dealKinds.forEach((kind) => {
      const inGroup = <T extends { exclusiveArea: number; dealCount: number }>(list: T[]) => list.filter((a) => group.includes(a.exclusiveArea))
      const dealt = kind === 'MONTHLY_RENT' ? inGroup(marker.deals.MONTHLY_RENT) : inGroup(marker.deals[kind])
      if (!dealt.length) return
      dealt.forEach((a) => dealsByArea.set(a.exclusiveArea, (dealsByArea.get(a.exclusiveArea) ?? 0) + a.dealCount))
      values[kind] = kind === 'MONTHLY_RENT' ? latestRent(inGroup(marker.deals.MONTHLY_RENT)) : monthAverage(inGroup(marker.deals[kind]))
    })
    // 평형의 대표 면적은 거래가 가장 많은 면적, 같으면 작은 면적이다
    const area = most(group, (a) => dealsByArea.get(a)!)
    const py = pyOfTypes(
      group,
      group.map((a) => byArea.get(a)!),
    )
    const deals = [...dealsByArea.values()].reduce((sum, n) => sum + n, 0)
    if (best && deals <= best.deals) continue
    if (ranges) {
      if (!within('PY', ranges.PY, py)) continue
      const priced = dealKinds.every((kind) => PRICE_RANGES[kind].every(([key, of]) => !isNarrowed(key, ranges[key]) || (values[kind] != null && within(key, ranges[key], of(values[kind])))))
      if (!priced) continue
    }
    best = { area, py, values, deals }
  }
  return best && { area: best.area, py: best.py, values: best.values }
}

/** 마커 한 줄에 적는 값: 그 거래 유형들 중 순서대로(매매 → 전세 → 월세) 대표 평형에 값이 있는 첫 번째 */
export function headline(st: MarkerStat, dealKinds: DealKind[]): { kind: DealKind; value: DealValue } {
  const kind = DEAL_KINDS.map((d) => d.kind).find((k) => dealKinds.includes(k) && st.values[k] != null)!
  return { kind, value: st.values[kind]! }
}
/** 값을 마커에 적는 짧은 글로 (24.5억, 월세는 1천/95) */
export const valueShort = (value: DealValue) => (value.monthlyRent == null ? wonShort(value.amount) : `${wonCompact(value.amount)}/${value.monthlyRent}`)
/** 값을 카드에 적는 글로 (24.5억, 월세는 1천 / 95만) */
export const valueText = (value: DealValue) => (value.monthlyRent == null ? wonShort(value.amount) : `${wonCompact(value.amount)} / ${wonCompact(value.monthlyRent)}`)
/** 마커 한 줄의 글. 거래 유형을 여럿 골랐을 때만 어느 유형의 값인지 앞에 한 글자를 붙인다 (매 24.5억) */
export function headlineText(st: MarkerStat, dealKinds: DealKind[]): string {
  const { kind, value } = headline(st, dealKinds)
  return `${dealKinds.length > 1 ? `${DEAL_KINDS.find((d) => d.kind === kind)!.short} ` : ''}${valueShort(value)}`
}

export function escapeHtml(text: string): string {
  return text.replace(/[&<>"']/g, (c) => `&#${c.charCodeAt(0)};`)
}
