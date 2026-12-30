// 지하철 노선의 상징색. 열쇠는 받은 노선명 그대로다 (subway_station.line_name).
// 운영 노선이 같은 철도 노선은 같은 색이다 (경부선·경인선·경원선·장항선은 1호선, 일산선은 3호선, 안산과천선·진접선은 4호선).
// 수도권 노선만 적는다. 여기 없는 노선은 색 없이(회색) 적는다

const LINE_1 = '#0052a4'
const LINE_3 = '#ef7c1c'
const LINE_4 = '#00a5de'
const LINE_7 = '#747f00'
const LINE_8 = '#e6186c'
const LINE_9 = '#bdb092'
const SUIN_BUNDANG = '#f5a200'
const GYEONGCHUN = '#0c8e72'

const COLORS: Record<string, string> = {
  '1호선': LINE_1,
  경부선: LINE_1,
  경인선: LINE_1,
  경원선: LINE_1,
  장항선: LINE_1,
  '2호선': '#00a84d',
  '3호선': LINE_3,
  일산선: LINE_3,
  '4호선': LINE_4,
  안산과천선: LINE_4,
  진접선: LINE_4,
  '5호선': '#996cac',
  '6호선': '#cd7c2f',
  '7호선': LINE_7,
  '도시철도 7호선': LINE_7,
  '8호선': LINE_8,
  '수도권 광역철도 8호선': LINE_8,
  '서울 도시철도 9호선': LINE_9,
  '수도권  도시철도 9호선': LINE_9,
  분당선: SUIN_BUNDANG,
  수인선: SUIN_BUNDANG,
  신분당선: '#d4003b',
  경의중앙선: '#77c4a3',
  경춘선: GYEONGCHUN,
  경강선: '#0054a6',
  서해선: '#81a914',
  인천국제공항선: '#0090d2',
  '인천지하철 1호선': '#7ca8d5',
  '인천지하철 2호선': '#ed8b00',
  '수도권 경량도시철도 신림선': '#6789ca',
  우이신설선: '#b0ce18',
  에버라인: '#509f22',
  김포도시철도: '#a17800',
  의정부: '#fda600',
}

/** 그 노선의 상징색. 노선명이 없거나 표에 없으면 null */
export const subwayLineColor = (lineName: string | null): string | null => (lineName ? (COLORS[lineName] ?? null) : null)

/** 이보다 밝은 바탕에는 흰 글자가 묻혀서 먹색 글자를 쓴다 (상대 휘도, 0~1) */
const BRIGHT = 0.4

/** '#rrggbb' 색의 상대 휘도 (WCAG 의 계산식). 검정이 0, 흰색이 1 */
function luminance(color: string): number {
  const [r, g, b] = [1, 3, 5].map((i) => {
    const c = parseInt(color.slice(i, i + 2), 16) / 255
    return c <= 0.03928 ? c / 12.92 : ((c + 0.055) / 1.055) ** 2.4
  })
  return 0.2126 * r + 0.7152 * g + 0.0722 * b
}

/** 그 바탕색 위에 적을 글자색. 밝은 바탕(분당선의 노랑 등)에는 먹색, 나머지와 색이 없을 때는 흰색 */
export const subwayLineInk = (color: string | null): string => (color && luminance(color) > BRIGHT ? '#191919' : '#fff')
