const numberFormat = new Intl.NumberFormat('ko-KR')

/** 만원 단위 금액을 '12억 5,000만' 형태로 바꾼다. */
export function formatAmount(manwon: number): string {
  const eok = Math.floor(manwon / 10000)
  const rest = manwon % 10000
  if (eok === 0) return `${numberFormat.format(rest)}만`
  if (rest === 0) return `${numberFormat.format(eok)}억`
  return `${numberFormat.format(eok)}억 ${numberFormat.format(rest)}만`
}

/** 차트 축에 쓰는 짧은 표기. 예: 12.5억 */
export function formatAmountShort(manwon: number): string {
  if (manwon < 10000) return `${numberFormat.format(manwon)}만`
  return `${Number((manwon / 10000).toFixed(1))}억`
}

/** 개수에 천 단위 쉼표와 단위를 붙인다. 값이 없으면 null. */
export function formatCount(value: number | null | undefined, unit: string): string | null {
  return value == null ? null : `${numberFormat.format(value)}${unit}`
}

export function formatArea(area: number): string {
  return `${Number(area.toFixed(2))}㎡`
}

/** 'YYYY-MM-DD' → 'YYYY.MM.DD' */
export function formatDate(date: string): string {
  return date.replaceAll('-', '.')
}

/** 'YYYY-MM' → 'YYYY년 M월' */
export function formatYearMonth(yearMonth: string): string {
  const [year, month] = yearMonth.split('-')
  return `${year}년 ${Number(month)}월`
}
