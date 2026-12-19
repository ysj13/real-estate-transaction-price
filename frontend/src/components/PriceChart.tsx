import { useMemo } from 'react'
import { CartesianGrid, Line, LineChart, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts'
import { formatAmount, formatAmountShort, formatYearMonth } from '../format'
import type { MonthlyPrice } from '../types'

export type Period = 'all' | '3y' | '1y'

const PERIOD_MONTHS: Record<Period, number | null> = { all: null, '3y': 36, '1y': 12 }

interface Point {
  yearMonth: string
  avgAmount: number | null
  dealCount: number
}

function addMonths(yearMonth: string, diff: number): string {
  const [year, month] = yearMonth.split('-').map(Number)
  const total = year * 12 + (month - 1) + diff
  return `${Math.floor(total / 12)}-${String((total % 12) + 1).padStart(2, '0')}`
}

/** 거래가 없는 달도 가로축에 자리를 차지하도록 빈 달을 채운다. */
function buildPoints(prices: MonthlyPrice[], area: number, period: Period): Point[] {
  const rows = prices.filter((price) => price.exclusiveArea === area)
  if (rows.length === 0) return []
  const byMonth = new Map(rows.map((row) => [row.yearMonth, row]))
  // 면적을 바꿔도 가로축이 흔들리지 않도록, 끝 달은 단지 전체의 가장 최근 거래 월로 맞춘다.
  const last = prices.reduce((max, price) => (price.yearMonth > max ? price.yearMonth : max), rows[rows.length - 1].yearMonth)
  const months = PERIOD_MONTHS[period]
  const first = months === null ? rows[0].yearMonth : addMonths(last, -(months - 1))
  const start = first < rows[0].yearMonth ? rows[0].yearMonth : first

  const points: Point[] = []
  for (let month = start; month <= last; month = addMonths(month, 1)) {
    const row = byMonth.get(month)
    points.push({ yearMonth: month, avgAmount: row?.avgAmount ?? null, dealCount: row?.dealCount ?? 0 })
  }
  return points
}

/** 긴 기간은 매년 1월에, 1년 이하는 두 달마다 눈금을 둔다. */
function buildTicks(points: Point[]): string[] {
  if (points.length <= 12) return points.filter((_, index) => index % 2 === 0).map((point) => point.yearMonth)
  const januaries = points.filter((point) => point.yearMonth.endsWith('-01')).map((point) => point.yearMonth)
  const step = Math.ceil(januaries.length / 6)
  return januaries.filter((_, index) => index % step === 0)
}

function ChartTooltip({ active, payload }: { active?: boolean; payload?: { payload: Point }[] }) {
  const point = payload?.[0]?.payload
  if (!active || !point) return null
  return (
    <div className="chart-tooltip">
      <p className="chart-tooltip-title">{formatYearMonth(point.yearMonth)}</p>
      {point.avgAmount === null ? (
        <p>거래 없음</p>
      ) : (
        <>
          <p className="chart-tooltip-value">{formatAmount(point.avgAmount)}</p>
          <p>거래 {point.dealCount}건 평균</p>
        </>
      )}
    </div>
  )
}

export function PriceChart({ prices, area, period }: { prices: MonthlyPrice[]; area: number; period: Period }) {
  const points = useMemo(() => buildPoints(prices, area, period), [prices, area, period])
  const ticks = useMemo(() => buildTicks(points), [points])

  if (points.every((point) => point.avgAmount === null)) {
    return <p className="state">이 기간에는 거래가 없습니다.</p>
  }

  const shortRange = points.length <= 12

  return (
    <div className="chart">
      <ResponsiveContainer width="100%" height={300}>
        <LineChart data={points} margin={{ top: 12, right: 16, bottom: 0, left: 0 }}>
          <CartesianGrid vertical={false} />
          <XAxis
            dataKey="yearMonth"
            ticks={ticks}
            interval={0}
            tickLine={false}
            tickMargin={8}
            tickFormatter={(value: string) => (shortRange ? `${value.slice(2, 4)}.${value.slice(5)}` : value.slice(0, 4))}
          />
          <YAxis
            width={56}
            tickLine={false}
            axisLine={false}
            domain={['auto', 'auto']}
            tickFormatter={(value: number) => formatAmountShort(value)}
          />
          <Tooltip content={<ChartTooltip />} isAnimationActive={false} />
          <Line
            type="linear"
            dataKey="avgAmount"
            strokeWidth={2}
            dot={shortRange ? { r: 4 } : false}
            activeDot={{ r: 5 }}
            connectNulls
            isAnimationActive={false}
          />
        </LineChart>
      </ResponsiveContainer>
    </div>
  )
}
