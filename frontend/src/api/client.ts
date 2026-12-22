import type {
  BuildingBoundary,
  BuildingDetail,
  BuildingSummary,
  Dong,
  MapMarker,
  MonthlyPrice,
  RegionBoundary,
  RegionSummary,
  RegionUnit,
  SearchResult,
  Trade,
} from '../types'
import { mockBuilding, mockBuildings, mockDongs, mockMonthlyPrices, mockRecentTrades } from './mock'

// 화면은 이 파일의 함수만 호출한다.
// VITE_USE_MOCK=false 로 실행하면 예시 데이터 대신 백엔드를 호출한다.
// 아래 주소와 응답 형태는 가정이므로, 백엔드 구현에 맞춰 이 파일만 고치면 된다.

export const USE_MOCK = import.meta.env.VITE_USE_MOCK !== 'false'
const BASE_URL = import.meta.env.VITE_API_BASE_URL ?? '/api'

export class NotFoundError extends Error {}

async function get<T>(path: string, signal?: AbortSignal): Promise<T> {
  const response = await fetch(`${BASE_URL}${path}`, { signal })
  if (response.status === 404) throw new NotFoundError('찾을 수 없습니다.')
  if (!response.ok) throw new Error(`요청에 실패했습니다. (${response.status})`)
  return response.json() as Promise<T>
}

/** 예시 데이터에도 로딩 상태가 보이도록 잠깐 기다린다. */
function delayed<T>(value: T): Promise<T> {
  return new Promise((resolve) => setTimeout(() => resolve(value), 150))
}

export function fetchDongs(): Promise<Dong[]> {
  return USE_MOCK ? delayed(mockDongs()) : get('/dongs')
}

export function fetchBuildings(legalDongName: string): Promise<BuildingSummary[]> {
  return USE_MOCK ? delayed(mockBuildings(legalDongName)) : get(`/buildings?legalDongName=${encodeURIComponent(legalDongName)}`)
}

export function fetchBuilding(id: number): Promise<BuildingDetail> {
  if (!USE_MOCK) return get(`/buildings/${id}`)
  const building = mockBuilding(id)
  return building ? delayed(building) : Promise.reject(new NotFoundError('찾을 수 없습니다.'))
}

export function fetchMonthlyPrices(id: number): Promise<MonthlyPrice[]> {
  return USE_MOCK ? delayed(mockMonthlyPrices(id)) : get(`/buildings/${id}/monthly-prices`)
}

export function fetchRecentTrades(id: number, limit = 20): Promise<Trade[]> {
  return USE_MOCK ? delayed(mockRecentTrades(id, limit)) : get(`/buildings/${id}/trades?limit=${limit}`)
}

/** 지도 조회 범위. 남서(sw)·북동(ne) 꼭짓점의 위도·경도 */
export interface MapBounds {
  swLat: string
  swLng: string
  neLat: string
  neLng: string
}

/** 범위 안의 지도 마커. 예시 데이터가 없어서 항상 백엔드를 호출한다. 범위가 너무 넓으면 백엔드가 거절한다. */
export function fetchMapMarkers(bounds: MapBounds, signal?: AbortSignal): Promise<MapMarker[]> {
  return get(`/map/markers?${new URLSearchParams({ ...bounds })}`, signal)
}

/** 넓은 배율에서 단지 대신 찍는 지역 요약. 그 단위의 지역을 전부 돌려준다. */
export function fetchRegionSummaries(unit: RegionUnit): Promise<RegionSummary[]> {
  return get(`/map/region-summaries?unit=${unit}`)
}

/** 강남구와 그 법정동의 경계. 지도에서 누른 지역을 선으로 강조할 때 쓴다. */
export function fetchRegionBoundaries(): Promise<RegionBoundary[]> {
  return get('/map/regions')
}

/** 단지 경계. 지도에서 누른 단지를 선으로 강조할 때 쓴다. */
export function fetchBuildingBoundary(id: number): Promise<BuildingBoundary> {
  return get(`/map/buildings/${id}/boundary`)
}

/** 단지와 지역(시군구, 법정동)을 이름으로 찾는다. 예시 데이터가 없어서 항상 백엔드를 호출한다. */
export function fetchSearch(word: string, signal?: AbortSignal): Promise<SearchResult> {
  return get(`/search?${new URLSearchParams({ q: word })}`, signal)
}
