import { useQuery } from '@tanstack/react-query'
import { useState } from 'react'
import { Link, useParams } from 'react-router-dom'
import { fetchBuilding, fetchMonthlyPrices, fetchRecentTrades, NotFoundError } from '../api/client'
import { PriceChart, type Period } from '../components/PriceChart'
import { TradeTable } from '../components/TradeTable'
import { formatArea, formatCount, formatDate } from '../format'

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
        단지를 찾을 수 없습니다. <Link to="/buildings">단지 목록으로</Link>
      </p>
    )
  }
  if (building.isPending) return <p className="state">단지 정보를 불러오는 중입니다.</p>
  if (building.isError) return <p className="state">단지 정보를 불러오지 못했습니다. 잠시 후 다시 시도해 주세요.</p>

  const detail = building.data
  const area = selectedArea ?? detail.exclusiveAreas[0] ?? null
  const address = [detail.legalDongName, detail.jibun].filter(Boolean).join(' ')
  const { householdCount, parkingCount } = detail
  const parkingPerHousehold =
    parkingCount != null && householdCount ? ` (세대당 ${(parkingCount / householdCount).toFixed(2)}대)` : ''
  const types = [detail.isMixedUse && '주상복합', detail.isLandLeasehold && '토지임대부'].filter(Boolean).join(', ')

  // [항목명, 값]. 값이 null 이면 '정보 없음'으로 표시한다.
  const infoItems: [string, string | null][] = [
    ['지번 주소', address || null],
    ['도로명 주소', detail.roadAddress],
    ['준공 연도', detail.buildYear ? `${detail.buildYear}년` : null],
    ['사용승인일', detail.approvedDate ? formatDate(detail.approvedDate) : null],
    ['세대수', formatCount(householdCount, '세대')],
    ['동수', formatCount(detail.dongCount, '개 동')],
    ['주차대수', parkingCount != null ? `${formatCount(parkingCount, '대')}${parkingPerHousehold}` : null],
    ['용적률', detail.floorAreaRatio != null ? `${detail.floorAreaRatio}%` : null],
    ['전용면적', detail.exclusiveAreas.length > 0 ? detail.exclusiveAreas.map(formatArea).join(', ') : null],
    ...(types ? [['구분', types] as [string, string]] : []),
  ]

  return (
    <article>
      <Link to="/buildings" className="back-link">
        ← 단지 목록
      </Link>
      <h1 className="page-title">{detail.name}</h1>

      <section className="card">
        <h2 className="card-title">단지 정보</h2>
        <dl className="info">
          {infoItems.map(([label, value]) => (
            <div key={label}>
              <dt>{label}</dt>
              <dd>{value ?? '정보 없음'}</dd>
            </div>
          ))}
        </dl>
      </section>

      <section className="card">
        <h2 className="card-title">월별 평균 실거래가</h2>
        <div className="filters">
          <div className="segmented" role="group" aria-label="전용면적">
            {detail.exclusiveAreas.map((value) => (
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
