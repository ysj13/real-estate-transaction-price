import { useQuery } from '@tanstack/react-query'
import { Link } from 'react-router-dom'
import { fetchBuildings } from '../api/client'
import { formatAmount, formatArea, formatDate } from '../format'

export function BuildingListPage() {
  const { data, isPending, isError } = useQuery({ queryKey: ['buildings'], queryFn: fetchBuildings })

  if (isPending) return <p className="state">단지 목록을 불러오는 중입니다.</p>
  if (isError) return <p className="state">단지 목록을 불러오지 못했습니다. 잠시 후 다시 시도해 주세요.</p>
  if (data.length === 0) return <p className="state">표시할 단지가 없습니다.</p>

  return (
    <section>
      <h1 className="page-title">단지 목록</h1>
      <p className="page-sub">서울 강남구 자곡동 · {data.length}개 단지</p>

      <ul className="building-list">
        {data.map((building) => (
          <li key={building.id}>
            <Link to={`/buildings/${building.id}`} className="building-card">
              <div>
                <p className="building-name">{building.name}</p>
                <p className="muted">{building.buildYear ? `${building.buildYear}년 준공` : '준공 연도 정보 없음'}</p>
              </div>
              <div className="building-latest">
                {building.latestDealAmount === null ? (
                  <p className="muted">거래 내역 없음</p>
                ) : (
                  <>
                    <p className="building-amount">{formatAmount(building.latestDealAmount)}</p>
                    <p className="muted">
                      {building.latestDealArea !== null && `${formatArea(building.latestDealArea)} · `}
                      {building.latestDealDate && formatDate(building.latestDealDate)}
                    </p>
                  </>
                )}
              </div>
            </Link>
          </li>
        ))}
      </ul>
    </section>
  )
}
