import { useQuery } from '@tanstack/react-query'
import { useState } from 'react'
import { Link, useParams } from 'react-router-dom'
import { fetchBuilding, fetchMonthlyPrices, fetchRecentTrades, NotFoundError } from '../api/client'
import { PriceChart, type Period } from '../components/PriceChart'
import { TradeTable } from '../components/TradeTable'
import { formatArea } from '../format'

const PERIODS: { value: Period; label: string }[] = [
  { value: 'all', label: '전체' },
  { value: '3y', label: '최근 3년' },
  { value: '1y', label: '최근 1년' },
]

export function BuildingDetailPage() {
  const id = Number(useParams().id)
  const [selectedArea, setSelectedArea] = useState<number | null>(null)
  const [period, setPeriod] = useState<Period>('all')

  const building = useQuery({ queryKey: ['building', id], queryFn: () => fetchBuilding(id), enabled: Number.isFinite(id) })
  const prices = useQuery({ queryKey: ['monthly-prices', id], queryFn: () => fetchMonthlyPrices(id), enabled: building.isSuccess })
  const trades = useQuery({ queryKey: ['trades', id], queryFn: () => fetchRecentTrades(id), enabled: building.isSuccess })

  if (!Number.isFinite(id) || building.error instanceof NotFoundError) {
    return (
      <p className="state">
        단지를 찾을 수 없습니다. <Link to="/">단지 목록으로</Link>
      </p>
    )
  }
  if (building.isPending) return <p className="state">단지 정보를 불러오는 중입니다.</p>
  if (building.isError) return <p className="state">단지 정보를 불러오지 못했습니다. 잠시 후 다시 시도해 주세요.</p>

  const detail = building.data
  const area = selectedArea ?? detail.areas[0] ?? null
  const address = [detail.umdNm, detail.jibun].filter(Boolean).join(' ')

  return (
    <article>
      <Link to="/" className="back-link">
        ← 단지 목록
      </Link>
      <h1 className="page-title">{detail.name}</h1>

      <section className="card">
        <h2 className="card-title">단지 정보</h2>
        <dl className="info">
          <div>
            <dt>지번 주소</dt>
            <dd>{address || '정보 없음'}</dd>
          </div>
          <div>
            <dt>도로명 주소</dt>
            <dd>{detail.roadAddress ?? '정보 없음'}</dd>
          </div>
          <div>
            <dt>준공 연도</dt>
            <dd>{detail.buildYear ? `${detail.buildYear}년` : '정보 없음'}</dd>
          </div>
          <div>
            <dt>전용면적</dt>
            <dd>{detail.areas.length > 0 ? detail.areas.map(formatArea).join(', ') : '정보 없음'}</dd>
          </div>
        </dl>
      </section>

      <section className="card">
        <h2 className="card-title">월별 평균 실거래가</h2>
        <div className="filters">
          <div className="segmented" role="group" aria-label="전용면적">
            {detail.areas.map((value) => (
              <button key={value} type="button" aria-pressed={value === area} onClick={() => setSelectedArea(value)}>
                {formatArea(value)}
              </button>
            ))}
          </div>
          <div className="segmented" role="group" aria-label="기간">
            {PERIODS.map((item) => (
              <button key={item.value} type="button" aria-pressed={item.value === period} onClick={() => setPeriod(item.value)}>
                {item.label}
              </button>
            ))}
          </div>
        </div>

        {prices.isPending && <p className="state">시세를 불러오는 중입니다.</p>}
        {prices.isError && <p className="state">시세를 불러오지 못했습니다.</p>}
        {prices.isSuccess && area !== null && <PriceChart prices={prices.data} area={area} period={period} />}
        <p className="muted chart-note">해제된 거래는 평균에서 제외했습니다. 거래가 없는 달은 선으로 이어 표시합니다.</p>
      </section>

      <section className="card">
        <h2 className="card-title">최근 거래</h2>
        {trades.isPending && <p className="state">거래 목록을 불러오는 중입니다.</p>}
        {trades.isError && <p className="state">거래 목록을 불러오지 못했습니다.</p>}
        {trades.isSuccess && <TradeTable trades={trades.data} />}
      </section>
    </article>
  )
}
