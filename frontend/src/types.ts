// 백엔드 조회 API가 돌려준다고 가정한 응답 형태.
// 금액 단위는 만원, 면적 단위는 ㎡, 날짜는 'YYYY-MM-DD', 연월은 'YYYY-MM'.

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
