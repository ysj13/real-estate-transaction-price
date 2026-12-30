const numberFormat = new Intl.NumberFormat('ko-KR')

/** 만원 단위 금액을 '12억 5,000만원' 형태로 바꾼다. */
export function formatAmount(manwon: number): string {
  const eok = Math.floor(manwon / 10000)
  const rest = manwon % 10000
  if (eok === 0) return `${numberFormat.format(rest)}만원`
  if (rest === 0) return `${numberFormat.format(eok)}억원`
  return `${numberFormat.format(eok)}억 ${numberFormat.format(rest)}만원`
}

/** '12.5억' 처럼 짧게 */
export function wonShort(manwon: number): string {
  return `${Number((manwon / 10000).toFixed(1))}억`
}

/** 억·천·만 중 맞는 단위 하나로 짧게 (245000 → 24.5억, 3000 → 3천, 150 → 150만, 0 → 0). 가격 범위와 월세의 보증금에 쓴다 */
export function wonCompact(manwon: number): string {
  if (manwon >= 10000) return `${Number((manwon / 10000).toFixed(1))}억`
  if (manwon >= 1000) return `${Number((manwon / 1000).toFixed(1))}천`
  return manwon === 0 ? '0' : `${manwon}만`
}

/** 만원 단위 금액을 100만원 단위로 반올림한다. 화면에 적는 평균 금액은 모두 이 단위다 */
export function roundToMillion(manwon: number): number {
  return Math.round(manwon / 100) * 100
}

/** '법정동 이름 + 지번' (예: 반포동 10). 지번이 없으면 법정동 이름만 */
export function dongAndJibun(building: { legalDongName: string; jibun: string | null }): string {
  return [building.legalDongName, building.jibun].filter(Boolean).join(' ')
}

/**
 * 화면에 적는 건물 이름. 건물 이름을 보여 주는 곳은 모두 이 함수를 거친다.
 * 대장에 건물명이 없는 건물은 '법정동 이름 + 지번'으로 대신한다.
 */
export function buildingLabel(building: { name: string | null; legalDongName: string; jibun: string | null }): string {
  return building.name || dongAndJibun(building)
}

/** 'YYYY-MM-DD' → 'YYYY.MM.DD' */
export function formatDate(date: string): string {
  return date.replaceAll('-', '.')
}

/** 'YYYY-MM-DD' → 'MM.DD'. 연도를 따로 적어 둔 목록에서 쓴다 */
export function formatMonthDay(date: string): string {
  return date.slice(5).replace('-', '.')
}

/** Date → 'YYYY-MM' */
export function yearMonthOf(date: Date): string {
  return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}`
}

/** 걷는 속도. 부동산 표시·광고에서 쓰는 분당 80m */
const WALK_METERS_PER_MINUTE = 80

/** 거리(미터)를 걷는 시간(분)으로 어림한다. 올림한다 (81m 는 2분) */
export function walkMinutes(meters: number): number {
  return Math.ceil(meters / WALK_METERS_PER_MINUTE)
}
