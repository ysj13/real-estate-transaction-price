import { useMemo, useState } from 'react'
import type { MouseEvent } from 'react'
import { formatAmount, roundToMillion, wonShort, yearMonthOf } from '../format'
import type { Sale } from '../types'
import { Segmented } from './Segmented'

const PERIODS: [number, string][] = [
  [12, '1년'],
  [36, '3년'],
  [60, '5년'],
  [0, '전체'],
]

// 그림 좌표 (viewBox 기준)
const W = 356
const LEFT = 40
const RIGHT = 8
const TOP = 22
const PRICE_BOTTOM = 150
const VOLUME_TOP = 162
const VOLUME_BASE = 196
const H = 218
/** 평균 선과 가리킨 점의 색. 화면의 대표색(MapPage.css 의 --accent)을 따른다 */
const ACCENT = 'var(--accent)'

/** 이번 달까지 거꾸로 count 개월. count 가 0이면 첫 거래 달부터 (적어도 12개월) */
function monthsFor(count: number, firstYearMonth: string | undefined): string[] {
  const now = new Date()
  let n = count
  if (!n) {
    const [y, m] = (firstYearMonth ?? yearMonthOf(now)).split('-').map(Number)
    n = Math.max(12, (now.getFullYear() - y) * 12 + (now.getMonth() + 1 - m) + 1)
  }
  return Array.from({ length: n }, (_, i) => yearMonthOf(new Date(now.getFullYear(), now.getMonth() - (n - 1 - i), 1)))
}

/**
 * 한 전용면적의 실거래가 그래프.
 * 위는 시세(월 평균 곡선 + 개별 거래 점), 아래는 월별 거래량 막대. 해제된 거래는 뺀다.
 * 가격이 동떨어진 거래(위아래 5%씩)는 축에 넣지 않아 점이 보이지 않을 수 있다. 내역에는 그대로 있다.
 */
export function TradeChart({ trades }: { trades: Sale[] }) {
  const [period, setPeriod] = useState(36)
  const [hover, setHover] = useState<number | null>(null)

  const chart = useMemo(() => {
    const valid = trades.filter((t) => !t.isCanceled)
    const firstYearMonth = valid.length ? valid[valid.length - 1].dealDate.slice(0, 7) : undefined
    const months = monthsFor(period, firstYearMonth)
    const index = new Map(months.map((ym, i) => [ym, i]))
    const ok = valid.filter((t) => index.has(t.dealDate.slice(0, 7)))
    if (!ok.length) return null

    const n = months.length
    const byMonth: Sale[][] = months.map(() => [])
    ok.forEach((t) => byMonth[index.get(t.dealDate.slice(0, 7))!].push(t))
    const avgs = byMonth.map((m) => (m.length ? m.reduce((a, t) => a + t.dealAmount, 0) / m.length : null))
    const counts = byMonth.map((m) => m.length)
    // 세로축은 월 평균 전부와 개별 거래의 가운데 90%를 담는다. 동떨어진 거래 몇 건이 축을 넓혀 선이 납작해지지 않게 한다
    const prices = ok.map((t) => t.dealAmount).sort((p, q) => p - q)
    const shownAvgs = avgs.filter((v): v is number => v !== null)
    const min = Math.min(prices[Math.floor((prices.length - 1) * 0.05)], ...shownAvgs)
    const max = Math.max(prices[Math.ceil((prices.length - 1) * 0.95)], ...shownAvgs)

    // 세로축 눈금: 1·2·5 단위로 떨어지는 간격 (만원)
    const raw = Math.max((max - min) / 3, 1000)
    const mag = 10 ** Math.floor(Math.log10(raw))
    const step = [1, 2, 5, 10].map((k) => k * mag).find((v) => v >= raw)!
    const lo = Math.floor(min / step) * step
    const hi = Math.ceil(max / step) * step > lo ? Math.ceil(max / step) * step : lo + step
    const ticks: number[] = []
    for (let v = lo; v <= hi + 1; v += step) ticks.push(v)

    const slot = (W - LEFT - RIGHT) / n
    const x = (i: number, day = 15) => LEFT + (i + day / 30) * slot
    const y = (p: number) => TOP + (1 - (p - lo) / (hi - lo)) * (PRICE_BOTTOM - TOP)
    const tradeX = (t: Sale) => x(index.get(t.dealDate.slice(0, 7))!, Number(t.dealDate.slice(8)))

    // 월 평균을 부드러운 곡선으로 잇는다
    const pts = avgs.flatMap((v, i) => (v === null ? [] : [[x(i), y(v)]]))
    const path = pts
      .map(([px, py], i) => {
        if (!i) return `M${px.toFixed(1)},${py.toFixed(1)}`
        const [, qy] = pts[i - 1]
        const mx = ((pts[i - 1][0] + px) / 2).toFixed(1)
        return `C${mx},${qy.toFixed(1)} ${mx},${py.toFixed(1)} ${px.toFixed(1)},${py.toFixed(1)}`
      })
      .join(' ')

    const maxCount = Math.max(1, ...counts)
    const barWidth = Math.min(9, slot * 0.7)
    // 가로축 눈금: 기간에 따라 3개월 / 1년 / 2년 간격
    const xLabels = months.flatMap((ym, i) => {
      const [yy, mm] = ym.split('-').map(Number)
      const on = n <= 12 ? mm % 3 === 1 : n <= 60 ? mm === 1 : mm === 1 && yy % 2 === 0
      return on && x(i) > LEFT + 16 && x(i) < W - 16 ? [{ x: x(i), text: ym.replace('-', '.') }] : []
    })

    return {
      months,
      avgs,
      counts,
      slot,
      ticks: ticks.map((v) => ({ y: y(v), text: wonShort(v) })),
      path,
      onlyPoint: pts.length === 1 ? pts[0] : null,
      // 축 밖으로 나가는 거래는 점을 찍지 않는다. 점이 많을수록 옅게 찍어 평균 선이 묻히지 않게 한다
      dots: ok.filter((t) => t.dealAmount >= lo && t.dealAmount <= hi).map((t) => ({ id: t.id, x: tradeX(t), y: y(t.dealAmount) })),
      dotOpacity: Math.max(0.25, Math.min(1, 60 / ok.length)),
      bars: counts.map((count, i) => ({ x: x(i) - barWidth / 2, h: (count / maxCount) * (VOLUME_BASE - VOLUME_TOP) })),
      barWidth,
      xs: months.map((_, i) => x(i)),
      ys: avgs.map((v) => (v === null ? null : y(v))),
      xLabels,
    }
  }, [trades, period])

  const onMove = (e: MouseEvent<HTMLDivElement>) => {
    if (!chart) return
    const r = e.currentTarget.getBoundingClientRect()
    const px = ((e.clientX - r.left) / r.width) * W
    setHover(Math.max(0, Math.min(chart.months.length - 1, Math.floor((px - LEFT) / chart.slot))))
  }
  const i = chart && hover !== null && hover < chart.months.length ? hover : null

  return (
    <>
      <Segmented
        className="periods"
        options={PERIODS}
        value={period}
        onChange={(value) => {
          setPeriod(value)
          setHover(null)
        }}
      />
      {!chart ? (
        <div className="empty-box rise" key={period}>
          이 기간에는 거래가 없습니다
        </div>
      ) : (
        <div className="chart-wrap rise" key={period} onMouseMove={onMove} onClick={onMove} onMouseLeave={() => setHover(null)}>
          {i !== null && (
            <div className="tip" style={{ left: `clamp(84px, ${(chart.xs[i] / W) * 100}%, calc(100% - 84px))` }}>
              <b>{chart.months[i].replace('-', '.')}</b>
              {chart.avgs[i] === null ? '거래 없음' : `${formatAmount(roundToMillion(chart.avgs[i]!))} · 실거래 ${chart.counts[i]}건`}
            </div>
          )}
          <svg viewBox={`0 0 ${W} ${H}`} style={{ width: '100%', display: 'block' }}>
            <line x1={LEFT} y1={VOLUME_BASE} x2={W} y2={VOLUME_BASE} stroke="#d5d9df" />
            {i !== null && <rect x={chart.xs[i] - 0.5} y={TOP - 8} width={1} height={VOLUME_BASE - TOP + 8} fill="#9aa1ab" />}
            {chart.ticks.map((t) => (
              <g key={t.y}>
                <line x1={LEFT} y1={t.y} x2={W} y2={t.y} stroke="#eceef1" />
                <text x={LEFT - 6} y={t.y + 4} fontSize={11} fill="#6b7280" textAnchor="end">
                  {t.text}
                </text>
              </g>
            ))}
            <text x={LEFT - 6} y={VOLUME_BASE - 10} fontSize={11} fill="#6b7280" textAnchor="end">
              거래량
            </text>
            {chart.bars.map((b, k) => (
              <rect key={k} x={b.x} y={VOLUME_BASE - b.h} width={chart.barWidth} height={b.h} fill="#b9bec7" />
            ))}
            <g opacity={chart.dotOpacity}>
              {chart.dots.map((d) => (
                <circle key={d.id} cx={d.x} cy={d.y} r={2} fill="#aeb4be" />
              ))}
            </g>
            <path d={chart.path} fill="none" style={{ stroke: ACCENT }} strokeWidth={3} strokeLinecap="round" strokeLinejoin="round" />
            {chart.onlyPoint && <circle cx={chart.onlyPoint[0]} cy={chart.onlyPoint[1]} r={3} style={{ fill: ACCENT }} />}
            {i !== null && chart.ys[i] !== null && <circle cx={chart.xs[i]} cy={chart.ys[i]!} r={5} style={{ fill: ACCENT }} stroke="#fff" strokeWidth={2} />}
            {chart.xLabels.map((l) => (
              <text key={l.text} x={l.x} y={H - 6} fontSize={11} fill="#6b7280" textAnchor="middle">
                {l.text}
              </text>
            ))}
          </svg>
        </div>
      )}
    </>
  )
}
