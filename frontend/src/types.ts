// 백엔드 조회 API 의 응답 형태.
// 금액 단위는 만원, 면적 단위는 ㎡, 날짜는 'YYYY-MM-DD', 연월은 'YYYY-MM'.

/** 주거 형태: 아파트, 연립·다세대, 오피스텔 */
export type HousingType = 'APT' | 'ROW' | 'OFFI'

/** 거래 유형: 매매, 전세, 월세. 월세는 가격이 보증금과 월세 둘이다 */
export type DealKind = 'SALE' | 'JEONSE' | 'MONTHLY_RENT'
/** 가격을 숫자 하나로 적는 거래 유형. 지역 요약은 이것만 받는다 */
export type SinglePriceDealKind = Exclude<DealKind, 'MONTHLY_RENT'>

export interface BuildingDetail {
  id: number
  housingType: HousingType
  /** 대장의 건물명이고 없으면 실거래 단지명. 둘 다 없는 건물이 있다. 화면에는 buildingLabel 로 적는다 */
  name: string | null
  /** 시도와 시군구 이름 (예: 서울특별시 서초구) */
  regionName: string | null
  legalDongName: string
  jibun: string | null
  /** 시도부터 적힌 도로명 주소 (예: 서울특별시 송파구 송파대로 345 (가락동)) */
  roadAddress: string | null
  // 건축물대장에서 온 값. 없는 건물이 있다.
  approvedDate: string | null
  householdCount: number | null
  dongCount: number | null
  /** 최고 층수 (지상) */
  maxFloor: number | null
  parkingCount: number | null
  /** 용적률 % */
  floorAreaRatio: number | null
  /** 건폐율 % */
  buildingCoverageRatio: number | null
  /** 건축물대장의 평형별 세대수와 공급면적. 전용면적이 작은 순이고, 평형이 없는 건물은 빈 목록. 전용면적은 실거래와 소수점 아래가 조금 다를 수 있다 */
  areaTypes: { exclusiveArea: number; supplyArea: number | null; householdCount: number }[]
  /** 대장의 평형이 실거래 면적과 맞는가. 맞지 않으면 평형별 세대수를 적지 않는다 (공급면적은 쓴다) */
  areaTypesMatchTrades: boolean
  exclusiveAreas: number[]
  /** 지도 마커 좌표 (WGS84). 좌표를 못 찾은 건물에는 없다 */
  latitude: number | null
  longitude: number | null
  /** 이 건물을 열었을 때 브라우저 탭에 적는 제목 */
  pageTitle: string
}

/** 매매 거래 한 줄 */
export interface Sale {
  id: number
  /** 실거래에 적힌 단지명. 한 건물로 묶인 여러 단지의 거래를 구분한다 */
  complexName: string | null
  dealDate: string
  exclusiveArea: number
  floor: number | null
  dealAmount: number
  isCanceled: boolean
}

/** 전세·월세 거래 한 줄. monthlyRent 가 0 이면 전세다 */
export interface Rent {
  id: number
  /** 실거래에 적힌 단지명. 한 건물로 묶인 여러 단지의 거래를 구분한다 */
  complexName: string | null
  dealDate: string
  exclusiveArea: number
  floor: number | null
  /** 보증금 (만원) */
  deposit: number
  /** 월세 (만원) */
  monthlyRent: number
  /** 받은 그대로의 계약 종류: 신규, 갱신. 적히지 않은 거래는 null */
  contractType: string | null
  /** 계약갱신요구권을 썼는지 */
  usedRenewalRight: boolean
}

/** 마커의 전용면적에 맞는 대장의 평형(1㎡ 미만으로 다른 것 중 공급면적이 있고 세대가 가장 많은 것)의 공급면적(㎡)과 세대수. 그런 평형이 없으면 둘 다 null. 평수를 내는 데 쓴다 */
interface MarkerAreaType {
  supplyArea: number | null
  householdCount: number | null
}

/** 마커에 붙는 전용면적 하나의 거래 요약. avgAmount 는 마지막으로 거래된 달(lastYearMonth, YYYYMM)의 평균(만원, 매매는 거래금액·전세는 보증금), lastDealCount 는 그 달의 거래 수. */
export interface MarkerArea extends MarkerAreaType {
  exclusiveArea: number
  dealCount: number
  avgAmount: number
  lastYearMonth: string
  lastDealCount: number
}

/** 마커에 붙는 전용면적 하나의 월세 요약. 가격은 평균이 아니라 가장 최근 계약(dealDate) 한 건의 보증금과 월세다 (만원). dealCount 는 전체 월세 거래 수 */
export interface MarkerMonthlyRent extends MarkerAreaType {
  exclusiveArea: number
  dealCount: number
  deposit: number
  monthlyRent: number
  dealDate: string
}

/** 지도 마커 하나. 좌표는 WGS84. 물은 거래 유형이 매매나 전세면 areaPrices 에, 월세면 monthlyRents 에 요약이 온다. 묻지 않은 쪽과 거래가 없는 건물은 빈 목록. */
export interface MapMarker {
  id: number
  /** 대장의 건물명이고 없으면 실거래 단지명. 둘 다 없는 건물이 있다. 화면에는 buildingLabel 로 적는다 */
  name: string | null
  legalDongName: string
  latitude: number
  longitude: number
  jibun: string | null
  householdCount: number | null
  /** 사용승인일. 요약 카드에 연차로 적는다. 모르면 null */
  approvedDate: string | null
  areaPrices: MarkerArea[]
  monthlyRents: MarkerMonthlyRent[]
}

/** 지역 요약을 묶는 단위: 시도, 시군구, 법정동 */
export type RegionUnit = 'SIDO' | 'SIGUNGU' | 'DONG'

/**
 * 지역 하나의 요약. representativeArea 는 그 지역에서 세대수가 가장 많은 평형대의 전용면적(㎡, 정수)이고,
 * averageAmount 는 그 평형대의 최근 1년 평균 거래가(만원)다. 최근 1년 거래가 없으면 둘 다 null
 */
export interface RegionSummary {
  unit: RegionUnit
  name: string
  latitude: number
  longitude: number
  representativeArea: number | null
  averageAmount: number | null
}

/** GeoJSON MultiPolygon. 좌표는 [경도, 위도] 순서 (WGS84) */
export interface Boundary {
  type: 'MultiPolygon'
  coordinates: number[][][][]
}

/** 건물 경계. 경계가 없으면 boundary 가 null */
export interface BuildingBoundary {
  boundary: Boundary | null
}

/** 검색 결과. 지역과 건물 모두 이름이 검색어로 시작하는 것이 먼저 온다. 건물은 이름으로 찾으므로 이름이 없는 건물은 나오지 않는다 */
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
    /** 결과에 든 까닭: 이름에 검색어가 있다(NAME), 찾은 지역 안에 있다(REGION), 이름이 맞는 첫 건물 가까이에 있다(NEARBY) */
    match: BuildingMatch
  }[]
  /** 이 뒤에 받을 건물이 더 있는가 */
  hasMoreBuildings: boolean
}
export type BuildingMatch = 'NAME' | 'REGION' | 'NEARBY'

/** 건물 가까이의 지하철역 한 줄 (역 하나의 노선 하나). 이름과 노선명은 받은 그대로다. distanceMeters 는 건물에서의 직선거리(미터) */
export interface NearbySubwayStation {
  name: string
  lineName: string | null
  distanceMeters: number
}

/** 건물 주변 정보. subwayStations 는 직선거리 1km 안의 역, 가까운 순 */
export interface Nearby {
  subwayStations: NearbySubwayStation[]
}
