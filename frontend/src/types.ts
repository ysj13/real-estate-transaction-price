// 백엔드 조회 API가 돌려준다고 가정한 응답 형태.
// 금액 단위는 만원, 면적 단위는 ㎡, 날짜는 'YYYY-MM-DD', 연월은 'YYYY-MM'.

export interface Dong {
  legalDongName: string
  buildingCount: number
}

export interface BuildingSummary {
  id: number
  name: string
  buildYear: number | null
  latestDealAmount?: number | null
  latestDealDate?: string | null
  latestDealExclusiveArea?: number | null
}

export interface BuildingDetail {
  id: number
  name: string
  /** 시도와 시군구 이름 (예: 서울특별시 서초구). 예시 데이터에는 없다 */
  regionName?: string | null
  legalDongName: string
  jibun: string | null
  roadAddress: string | null
  buildYear: number | null
  // 대장(없으면 K-apt) 값. 예시 데이터에는 없어서 선택 항목으로 둔다.
  approvedDate?: string | null
  householdCount?: number | null
  dongCount?: number | null
  parkingCount?: number | null
  /** 용적률 % */
  floorAreaRatio?: number | null
  /** 건폐율 % */
  /** 건축물대장의 평형별 세대수와 공급면적. 대장에서 못 찾은 단지는 빈 목록. 전용면적은 실거래와 소수점 아래가 조금 다를 수 있다 */
  areaTypes: { exclusiveArea: number; supplyArea: number | null; householdCount: number }[]
  buildingCoverageRatio?: number | null
  isMixedUse?: boolean
  isLandLeasehold?: boolean
  exclusiveAreas: number[]
  /** 지도 마커 좌표 (WGS84). 좌표를 못 찾은 단지와 예시 데이터에는 없다 */
  latitude?: number | null
  longitude?: number | null
}

export interface MonthlyPrice {
  yearMonth: string
  exclusiveArea: number
  avgAmount: number
  dealCount: number
}

export interface Trade {
  id: number
  dealDate: string
  exclusiveArea: number
  floor: number | null
  dealAmount: number
  isCanceled: boolean
}

/** 마커에 붙는 전용면적 하나의 거래 요약. avgAmount 는 마지막으로 거래된 달(lastYearMonth, YYYYMM)의 평균(만원), lastDealCount 는 그 달의 거래 수. */
export interface MarkerArea {
  exclusiveArea: number
  dealCount: number
  avgAmount: number
  lastYearMonth: string
  lastDealCount: number
}

/** 지도 마커 하나. 좌표는 WGS84. 거래가 없으면 latestDeal* 가 null 이고 areaPrices 는 빈 목록. */
export interface MapMarker {
  id: number
  name: string
  legalDongName: string
  latitude: number
  longitude: number
  latestDealAmount: number | null
  latestDealDate: string | null
  latestDealExclusiveArea: number | null
  jibun: string | null
  householdCount: number | null
  areaPrices: MarkerArea[]
}

/** 지역 요약을 묶는 단위: 시도, 시군구, 법정동 */
export type RegionUnit = 'SIDO' | 'SIGUNGU' | 'DONG'

/**
 * 지역 하나의 요약. representativeArea 는 그 지역에서 세대수가 가장 많은 평형대의 전용면적(㎡, 정수)이고,
 * averageAmount 는 그 평형대의 최근 1년 평균 거래가(만원)다. 최근 1년 거래가 없으면 둘 다 null
 */
export interface RegionSummary {
  unit: RegionUnit
  code: string
  name: string
  latitude: number
  longitude: number
  buildingCount: number
  representativeArea: number | null
  averageAmount: number | null
}

/** GeoJSON MultiPolygon. 좌표는 [경도, 위도] 순서 (WGS84) */
export interface Boundary {
  type: 'MultiPolygon'
  coordinates: number[][][][]
}

/** 지역 경계 하나. level 은 SIGUNGU(구) 또는 DONG(법정동) */
export interface RegionBoundary {
  code: string
  level: string
  name: string
  boundary: Boundary
}

/** 단지 경계. 경계가 없으면 boundary 가 null */
export interface BuildingBoundary {
  buildingId: number
  boundary: Boundary | null
}

/** 검색 결과. 지역과 단지 모두 이름이 검색어로 시작하는 것이 먼저 온다 */
export interface SearchResult {
  regions: {
    unit: RegionUnit
    code: string
    name: string
    /** 시군구는 시도 이름, 법정동은 시도와 시군구 이름 */
    parentName: string | null
    latitude: number
    longitude: number
  }[]
  buildings: {
    id: number
    name: string
    regionName: string | null
    legalDongName: string
    latitude: number
    longitude: number
    householdCount: number | null
  }[]
}
