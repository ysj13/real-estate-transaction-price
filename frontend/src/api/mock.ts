import type { BuildingDetail, BuildingSummary, Dong, MonthlyPrice, Trade } from '../types'

// 백엔드가 준비되기 전까지 쓰는 예시 데이터. 실제 단지나 실제 거래가 아니다.
// 시드가 고정된 난수로 만들어 새로 고쳐도 같은 값이 나온다.

function createRandom(seed: number) {
  let state = seed
  return () => {
    state = (state * 1664525 + 1013904223) % 4294967296
    return state / 4294967296
  }
}

interface MockBuilding {
  detail: BuildingDetail
  /** 2016년 1월 기준 ㎡당 가격(만원) */
  basePerArea: number
  floors: number
}

const buildings: MockBuilding[] = [
  { detail: { id: 1, name: '예시마을 1단지', legalDongName: '자곡동', jibun: '101', roadAddress: '예시로1길 10', buildYear: 2014, exclusiveAreas: [59.97, 84.98, 101.94], areaTypes: [] }, basePerArea: 1050, floors: 15 },
  { detail: { id: 2, name: '예시마을 2단지', legalDongName: '자곡동', jibun: '202', roadAddress: '예시로2길 25', buildYear: 2013, exclusiveAreas: [59.86, 84.93], areaTypes: [] }, basePerArea: 980, floors: 12 },
  { detail: { id: 3, name: '예시힐스', legalDongName: '자곡동', jibun: '303-1', roadAddress: '예시로3길 7', buildYear: 2015, exclusiveAreas: [74.72, 84.99, 114.6], areaTypes: [] }, basePerArea: 1120, floors: 18 },
  { detail: { id: 4, name: '예시포레', legalDongName: '자곡동', jibun: '404', roadAddress: '예시로4길 31', buildYear: 2014, exclusiveAreas: [49.9, 59.92], areaTypes: [] }, basePerArea: 930, floors: 10 },
  { detail: { id: 5, name: '예시파크', legalDongName: '자곡동', jibun: '505', roadAddress: null, buildYear: null, exclusiveAreas: [84.87], areaTypes: [] }, basePerArea: 1010, floors: 20 },
]

const START_YEAR = 2016
const END_YEAR = 2026
const END_MONTH = 11

/** 연도별 시세 수준(2016년 = 1). 오르내림이 있는 모양만 흉내 낸 값이다. */
const yearlyLevel: Record<number, number> = {
  2016: 1.0, 2017: 1.12, 2018: 1.38, 2019: 1.5, 2020: 1.78, 2021: 2.1,
  2022: 2.02, 2023: 1.8, 2024: 1.98, 2025: 2.15, 2026: 2.24,
}

const pad = (n: number) => String(n).padStart(2, '0')

function buildTrades(): Map<number, Trade[]> {
  const result = new Map<number, Trade[]>()
  let nextId = 1
  for (const building of buildings) {
    const random = createRandom(building.detail.id * 7919)
    const trades: Trade[] = []
    for (let year = START_YEAR; year <= END_YEAR; year++) {
      const lastMonth = year === END_YEAR ? END_MONTH : 12
      for (let month = 1; month <= lastMonth; month++) {
        const nextLevel = yearlyLevel[year + 1] ?? yearlyLevel[year]
        const level = yearlyLevel[year] + ((nextLevel - yearlyLevel[year]) * (month - 1)) / 12
        for (const area of building.detail.exclusiveAreas) {
          // 한 달에 0~3건. 거래가 없는 달도 생긴다.
          const dealCount = Math.floor(random() * 3.4)
          for (let i = 0; i < dealCount; i++) {
            const floor = 1 + Math.floor(random() * building.floors)
            const noise = 0.94 + random() * 0.12 + (floor / building.floors) * 0.03
            const amount = Math.round((building.basePerArea * area * level * noise) / 500) * 500
            trades.push({
              id: nextId++,
              dealDate: `${year}-${pad(month)}-${pad(1 + Math.floor(random() * 28))}`,
              exclusiveArea: area,
              floor,
              dealAmount: amount,
              isCanceled: random() < 0.02,
            })
          }
        }
      }
    }
    trades.sort((a, b) => b.dealDate.localeCompare(a.dealDate) || b.id - a.id)
    result.set(building.detail.id, trades)
  }
  return result
}

const tradesByBuilding = buildTrades()

export function mockDongs(): Dong[] {
  return [{ legalDongName: '자곡동', buildingCount: buildings.length }]
}

export function mockBuildings(legalDongName: string): BuildingSummary[] {
  return buildings.filter(({ detail }) => detail.legalDongName === legalDongName).map(({ detail }) => {
    const latest = tradesByBuilding.get(detail.id)?.find((trade) => !trade.isCanceled)
    return {
      id: detail.id,
      name: detail.name,
      buildYear: detail.buildYear,
      latestDealAmount: latest?.dealAmount ?? null,
      latestDealDate: latest?.dealDate ?? null,
      latestDealExclusiveArea: latest?.exclusiveArea ?? null,
    }
  })
}

export function mockBuilding(id: number): BuildingDetail | null {
  return buildings.find((building) => building.detail.id === id)?.detail ?? null
}

/** 해제된 거래는 평균에서 뺀다. */
export function mockMonthlyPrices(id: number): MonthlyPrice[] {
  const groups = new Map<string, { yearMonth: string; area: number; sum: number; count: number }>()
  for (const trade of tradesByBuilding.get(id) ?? []) {
    if (trade.isCanceled) continue
    const yearMonth = trade.dealDate.slice(0, 7)
    const key = `${yearMonth}|${trade.exclusiveArea}`
    const group = groups.get(key) ?? { yearMonth, area: trade.exclusiveArea, sum: 0, count: 0 }
    group.sum += trade.dealAmount
    group.count += 1
    groups.set(key, group)
  }
  return [...groups.values()]
    .map((group) => ({
      yearMonth: group.yearMonth,
      exclusiveArea: group.area,
      avgAmount: Math.round(group.sum / group.count),
      dealCount: group.count,
    }))
    .sort((a, b) => a.yearMonth.localeCompare(b.yearMonth))
}

export function mockRecentTrades(id: number, limit: number): Trade[] {
  return (tradesByBuilding.get(id) ?? []).slice(0, limit)
}
