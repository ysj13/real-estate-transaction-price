import { useQuery } from '@tanstack/react-query'
import { Link, useSearchParams } from 'react-router-dom'
import { fetchBuildings, fetchDongs } from '../api/client'
import { formatAmount, formatArea, formatDate } from '../format'

export function BuildingListPage() {
  // 고른 동은 주소(?dong=)에 남겨서, 상세 화면에서 돌아와도 같은 동이 보이게 한다.
  const [searchParams, setSearchParams] = useSearchParams()
  const dongs = useQuery({ queryKey: ['dongs'], queryFn: fetchDongs })
  const selected = searchParams.get('dong') ?? dongs.data?.[0]?.legalDongName ?? null
  const buildings = useQuery({
    queryKey: ['buildings', selected],
    queryFn: () => fetchBuildings(selected!),
    enabled: selected !== null,
  })

  if (dongs.isPending) return <p className="state">법정동 목록을 불러오는 중입니다.</p>
  if (dongs.isError) return <p className="state">법정동 목록을 불러오지 못했습니다. 잠시 후 다시 시도해 주세요.</p>
  if (dongs.data.length === 0) return <p className="state">표시할 단지가 없습니다.</p>

  return (
    <section>
      <h1 className="page-title">단지 목록</h1>
      <p className="page-sub">
        서울 강남구 {selected}
        {buildings.isSuccess && ` · ${buildings.data.length}개 단지`}
      </p>

      <div className="segmented dong-filter" role="group" aria-label="법정동">
        {dongs.data.map((dong) => (
          <button
            key={dong.legalDongName}
            type="button"
            aria-pressed={dong.legalDongName === selected}
            onClick={() => setSearchParams({ dong: dong.legalDongName })}
          >
            {dong.legalDongName} <span className="muted">{dong.buildingCount}</span>
          </button>
        ))}
      </div>

      {buildings.isPending && <p className="state">단지 목록을 불러오는 중입니다.</p>}
      {buildings.isError && <p className="state">단지 목록을 불러오지 못했습니다. 잠시 후 다시 시도해 주세요.</p>}
      {buildings.isSuccess && buildings.data.length === 0 && <p className="state">이 동에는 표시할 단지가 없습니다.</p>}
      {buildings.isSuccess && (
        <ul className="building-list">
          {buildings.data.map((building) => (
            <li key={building.id}>
              <Link to={`/buildings/${building.id}`} className="building-card">
                <div>
                  <p className="building-name">{building.name}</p>
                  <p className="muted">{building.buildYear ? `${building.buildYear}년 준공` : '준공 연도 정보 없음'}</p>
                </div>
                <div className="building-latest">
                  {building.latestDealAmount == null ? (
                    <p className="muted">거래 내역 없음</p>
                  ) : (
                    <>
                      <p className="building-amount">{formatAmount(building.latestDealAmount)}</p>
                      <p className="muted">
                        {building.latestDealExclusiveArea != null && `${formatArea(building.latestDealExclusiveArea)} · `}
                        {building.latestDealDate && formatDate(building.latestDealDate)}
                      </p>
                    </>
                  )}
                </div>
              </Link>
            </li>
          ))}
        </ul>
      )}
    </section>
  )
}
