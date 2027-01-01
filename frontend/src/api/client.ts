import type { BuildingBoundary, BuildingDetail, DealKind, HousingType, Nearby, MapMarker, RegionSummary, RegionUnit, Rent, SearchResult, Sale, SinglePriceDealKind } from '../types'

// 화면은 이 파일의 함수만 호출한다. 주소는 백엔드의 /api 아래다.

const BASE_URL = import.meta.env.VITE_API_BASE_URL ?? '/api'

/** 백엔드가 실패로 답한 경우. status 는 HTTP 상태 코드다 (없는 건물은 404) */
export class ApiError extends Error {
  readonly status: number

  constructor(status: number) {
    super(`요청에 실패했습니다. (${status})`)
    this.status = status
  }
}

async function get<T>(path: string, signal?: AbortSignal): Promise<T> {
  const response = await fetch(`${BASE_URL}${path}`, { signal })
  if (!response.ok) throw new ApiError(response.status)
  return response.json() as Promise<T>
}

export function fetchBuilding(id: number): Promise<BuildingDetail> {
  return get(`/buildings/${id}`)
}

/** 건물의 매매 거래 전부. 계약일 최신순 */
export function fetchSales(id: number): Promise<Sale[]> {
  return get(`/buildings/${id}/sales`)
}

/** 건물의 전세·월세 거래 전부. 계약일 최신순 */
export function fetchRents(id: number): Promise<Rent[]> {
  return get(`/buildings/${id}/rents`)
}

/** 건물 주변 정보 (지하철역) */
export function fetchNearby(id: number): Promise<Nearby> {
  return get(`/buildings/${id}/nearby`)
}

/** 지도 조회 범위. 남서(sw)·북동(ne) 꼭짓점의 위도·경도 */
export interface MapBounds {
  swLat: string
  swLng: string
  neLat: string
  neLng: string
}

/**
 * 범위 안에 있는 그 주거 형태들 건물의 지도 마커. 가격은 그 거래 유형의 것이다. 범위가 너무 넓으면 백엔드가 거절한다.
 * dealtOnly: 그 거래 유형의 거래가 없는 건물은 받지 않는다
 */
export function fetchMapMarkers(bounds: MapBounds, housingTypes: HousingType[], dealKind: DealKind, dealtOnly: boolean, signal?: AbortSignal): Promise<MapMarker[]> {
  return get(`/map/markers?${new URLSearchParams({ ...bounds, housingTypes: housingTypes.join(','), dealKind, dealtOnly: String(dealtOnly) })}`, signal)
}

/** 넓은 배율에서 건물 대신 찍는 지역 요약. 그 주거 형태들의 건물이 있는 그 단위의 지역을 전부 돌려준다. 가격은 그 거래 유형의 것이다 (월세는 받지 않는다). */
export function fetchRegionSummaries(unit: RegionUnit, housingTypes: HousingType[], dealKind: SinglePriceDealKind): Promise<RegionSummary[]> {
  return get(`/map/region-summaries?${new URLSearchParams({ unit, housingTypes: housingTypes.join(','), dealKind })}`)
}

/** 건물 경계. 지도에서 고른 건물을 선으로 강조할 때 쓴다. */
export function fetchBuildingBoundary(id: number): Promise<BuildingBoundary> {
  return get(`/map/buildings/${id}/boundary`)
}

/** 그 주거 형태들의 건물과 그 건물이 있는 지역(시군구, 법정동)을 이름으로 찾는다. 지도 중심(center)을 주면 가까운 것이 먼저 온다. */
/** buildingOffset: 건물 목록에서 건너뛸 수. 그다음 5개가 온다 */
export function fetchSearch(word: string, housingTypes: HousingType[], center: MapCenter | null, buildingOffset: number, signal?: AbortSignal): Promise<SearchResult> {
  const params = new URLSearchParams({ q: word, housingTypes: housingTypes.join(','), buildingOffset: String(buildingOffset) })
  if (center) {
    // 소수 셋째 자리(약 100m)까지만 보낸다. 가까운 순서를 정하는 데는 그 정도면 된다
    params.set('centerLat', center.latitude.toFixed(3))
    params.set('centerLng', center.longitude.toFixed(3))
  }
  return get(`/search?${params}`, signal)
}

/** 지도 중심 좌표 (WGS84). */
export type MapCenter = { latitude: number; longitude: number }
