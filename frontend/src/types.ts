// 백엔드 조회 API가 돌려준다고 가정한 응답 형태.
// 금액 단위는 만원, 면적 단위는 ㎡, 날짜는 'YYYY-MM-DD', 연월은 'YYYY-MM'.

export interface Dong {
  umdNm: string
  buildingCount: number
}

export interface BuildingSummary {
  id: number
  name: string
  buildYear: number | null
  latestDealAmount?: number | null
  latestDealDate?: string | null
  latestDealArea?: number | null
}

export interface BuildingDetail {
  id: number
  name: string
  umdNm: string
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
  isMixedUse?: boolean
  isLandLeasehold?: boolean
  areas: number[]
}

export interface MonthlyPrice {
  yearMonth: string
  area: number
  avgAmount: number
  dealCount: number
}

export interface Trade {
  id: number
  dealDate: string
  area: number
  floor: number | null
  dealAmount: number
  isCanceled: boolean
}

/** 지도 마커 하나. 좌표는 WGS84. 거래가 없으면 latestDeal* 가 null. */
export interface MapMarker {
  id: number
  name: string
  umdNm: string
  latitude: number
  longitude: number
  latestDealAmount: number | null
  latestDealDate: string | null
  latestDealArea: number | null
}
