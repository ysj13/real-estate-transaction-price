import type { BuildingBoundary, BuildingDetail, HousingType, MapMarker, RegionSummary, RegionUnit, Rent, SearchResult, Trade } from '../types'

// 화면은 이 파일의 함수만 호출한다. 주소는 백엔드의 /api 아래다.

const BASE_URL = import.meta.env.VITE_API_BASE_URL ?? '/api'

async function get<T>(path: string, signal?: AbortSignal): Promise<T> {
  const response = await fetch(`${BASE_URL}${path}`, { signal })
  if (!response.ok) throw new Error(`요청에 실패했습니다. (${response.status})`)
  return response.json() as Promise<T>
}

export function fetchBuilding(id: number): Promise<BuildingDetail> {
  return get(`/buildings/${id}`)
}

/** 건물의 매매 거래 전부. 계약일 최신순 */
export function fetchTrades(id: number): Promise<Trade[]> {
  return get(`/buildings/${id}/trades`)
}

/** 건물의 전세·월세 거래 전부. 계약일 최신순 */
export function fetchRents(id: number): Promise<Rent[]> {
  return get(`/buildings/${id}/rents`)
}

/** 지도 조회 범위. 남서(sw)·북동(ne) 꼭짓점의 위도·경도 */
export interface MapBounds {
  swLat: string
  swLng: string
  neLat: string
  neLng: string
}

/** 범위 안에 있는 그 주거 형태들 건물의 지도 마커. 범위가 너무 넓으면 백엔드가 거절한다. */
export function fetchMapMarkers(bounds: MapBounds, housingTypes: HousingType[], signal?: AbortSignal): Promise<MapMarker[]> {
  return get(`/map/markers?${new URLSearchParams({ ...bounds, housingTypes: housingTypes.join(',') })}`, signal)
}

/** 넓은 배율에서 건물 대신 찍는 지역 요약. 그 주거 형태들의 건물이 있는 그 단위의 지역을 전부 돌려준다. */
export function fetchRegionSummaries(unit: RegionUnit, housingTypes: HousingType[]): Promise<RegionSummary[]> {
  return get(`/map/region-summaries?${new URLSearchParams({ unit, housingTypes: housingTypes.join(',') })}`)
}

/** 건물 경계. 지도에서 고른 건물을 선으로 강조할 때 쓴다. */
export function fetchBuildingBoundary(id: number): Promise<BuildingBoundary> {
  return get(`/map/buildings/${id}/boundary`)
}

/** 그 주거 형태들의 건물과 그 건물이 있는 지역(시군구, 법정동)을 이름으로 찾는다. */
export function fetchSearch(word: string, housingTypes: HousingType[], signal?: AbortSignal): Promise<SearchResult> {
  return get(`/search?${new URLSearchParams({ q: word, housingTypes: housingTypes.join(',') })}`, signal)
}
