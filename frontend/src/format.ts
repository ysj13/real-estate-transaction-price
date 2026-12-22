const numberFormat = new Intl.NumberFormat('ko-KR')

/** 만원 단위 금액을 '12억 5,000만' 형태로 바꾼다. */
export function formatAmount(manwon: number): string {
  const eok = Math.floor(manwon / 10000)
  const rest = manwon % 10000
  if (eok === 0) return `${numberFormat.format(rest)}만`
  if (rest === 0) return `${numberFormat.format(eok)}억`
  return `${numberFormat.format(eok)}억 ${numberFormat.format(rest)}만`
}

/** 'YYYY-MM-DD' → 'YYYY.MM.DD' */
export function formatDate(date: string): string {
  return date.replaceAll('-', '.')
}
