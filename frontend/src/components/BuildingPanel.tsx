import { useQuery } from '@tanstack/react-query'
import { useEffect, useLayoutEffect, useRef, useState } from 'react'
import { fetchBuilding, fetchRecentTrades } from '../api/client'
import { formatAmount, formatDate } from '../format'
import { pyOf } from '../mapUtil'
import type { BuildingDetail, Trade } from '../types'
import { TradeChart } from './TradeChart'

/** 패널이 한 번에 받아 오는 거래 수. 백엔드 상한과 같다 */
const TRADE_LIMIT = 1000

const count = (value: number | null | undefined, unit = '') => (value == null ? '-' : `${value.toLocaleString('ko-KR')}${unit}`)
const average = (list: Trade[]) => list.reduce((sum, t) => sum + t.dealAmount, 0) / list.length

/** 시도 이름을 흔히 쓰는 짧은 이름으로 줄인다 (서울특별시 → 서울, 경기도 → 경기) */
const shortSido = (name: string) => name.replace(/(특별자치시|특별자치도|특별시|광역시|도)$/, '')

/** 지번 주소와 도로명 주소. 둘 다 시도부터 적는다. 도로명이 없으면 null */
function addresses(b: BuildingDetail): { jibun: string; road: string | null } {
  const [sido, ...rest] = (b.regionName ?? '').split(' ').filter(Boolean)
  const sigungu = rest.join(' ')
  const region = [sido && shortSido(sido), sigungu].filter(Boolean)
  const jibun = [...region, b.legalDongName, b.jibun].filter(Boolean).join(' ')
  return { jibun, road: b.roadAddress ? [...region, b.roadAddress].join(' ') : null }
}

/** 이름 아래 한 줄 요약: 유형 · 세대수 · 동수 · 준공. 값이 없는 항목은 뺀다 */
function summary(b: BuildingDetail): string[] {
  const year = b.approvedDate ? Number(b.approvedDate.slice(0, 4)) : b.buildYear
  const built = b.approvedDate ? b.approvedDate.slice(0, 7).replace('-', '.') : b.buildYear != null ? `${b.buildYear}년` : null
  return [
    b.isMixedUse ? '주상복합' : '아파트',
    b.householdCount != null ? `${b.householdCount.toLocaleString('ko-KR')}세대` : null,
    b.dongCount != null ? `${b.dongCount.toLocaleString('ko-KR')}개동` : null,
    built && year != null ? `${built} (${new Date().getFullYear() - year + 1}년차)` : null,
  ].filter((v): v is string => v != null)
}

/** 가장 최근 달 평균과 12개월 전(없으면 그 앞뒤 2개월 안) 평균을 비교한다. 없으면 null. valid 는 최신순 */
function yearChange(valid: Trade[]): number | null {
  if (!valid.length) return null
  const byMonth = new Map<string, Trade[]>()
  valid.forEach((t) => {
    const ym = t.dealDate.slice(0, 7)
    byMonth.set(ym, [...(byMonth.get(ym) ?? []), t])
  })
  const [year, month] = valid[0].dealDate.slice(0, 7).split('-').map(Number)
  const now = average(byMonth.get(valid[0].dealDate.slice(0, 7))!)
  for (const back of [12, 11, 13, 10, 14]) {
    const d = new Date(year, month - 1 - back, 1)
    const before = byMonth.get(`${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}`)
    if (before) return ((now - average(before)) / average(before)) * 100
  }
  return null
}

interface Props {
  buildingId: number
  /** 보여 줄 전용면적. 없으면 단지의 첫 면적 */
  area: number | null
  onAreaChange: (area: number) => void
  onClose: () => void
}

/** 닫기 버튼의 X. 글자(×)는 글꼴마다 위치가 달라 가운데에 오지 않아서 도형으로 그린다 */
function CloseIcon() {
  return (
    <svg width="12" height="12" viewBox="0 0 12 12" aria-hidden="true">
      <path d="M1.5 1.5l9 9M10.5 1.5l-9 9" stroke="currentColor" strokeWidth="1.6" strokeLinecap="round" />
    </svg>
  )
}

/** 지도 왼쪽의 단지 상세 패널: 건물명 → 기본 정보 → 실거래가 → 단지 상세 정보 → 주변 정보 → 호재 */
export function BuildingPanel({ buildingId, area, onAreaChange, onClose }: Props) {
  const building = useQuery({ queryKey: ['building', buildingId], queryFn: () => fetchBuilding(buildingId) })
  const tradesQuery = useQuery({
    queryKey: ['trades', buildingId, TRADE_LIMIT],
    queryFn: () => fetchRecentTrades(buildingId, TRADE_LIMIT),
  })
  const [more, setMore] = useState({ key: '', shown: 5 })
  const panelRef = useRef<HTMLElement>(null)
  const barRef = useRef<HTMLDivElement>(null)

  const b = building.data
  const selectedArea = area ?? b?.exclusiveAreas[0] ?? null
  // 실거래 내역은 5건만 먼저 보여 주고, 단지나 면적이 바뀌면 다시 5건부터
  const listKey = `${buildingId}-${selectedArea}`
  const shown = more.key === listKey ? more.shown : 5

  // 오른쪽의 얇은 스크롤 막대: 위치와 길이를 스크롤 상태에 맞춘다
  const updateBar = () => {
    const panel = panelRef.current
    const bar = barRef.current
    if (!panel || !bar) return
    const view = panel.clientHeight
    const total = panel.scrollHeight
    if (total <= view + 1) {
      bar.hidden = true
      return
    }
    const pad = 28
    const track = view - pad * 2
    const length = Math.max(32, (view / total) * track)
    bar.hidden = false
    bar.style.height = `${length}px`
    bar.style.top = `${panel.offsetTop + pad + (panel.scrollTop / (total - view)) * (track - length)}px`
  }
  useLayoutEffect(updateBar)
  useEffect(() => {
    window.addEventListener('resize', updateBar)
    return () => window.removeEventListener('resize', updateBar)
  }, [])
  useEffect(() => {
    panelRef.current?.scrollTo(0, 0)
  }, [buildingId])

  const trades = (tradesQuery.data ?? []).filter((t) => t.exclusiveArea === selectedArea)
  const valid = trades.filter((t) => !t.isCanceled)
  const last = valid[0]
  // 가장 최근에 거래가 있었던 달의 평균 (해제 거래 제외, 100만원 단위 반올림)
  const monthAverage = last
    ? Math.round(average(valid.filter((t) => t.dealDate.slice(0, 7) === last.dealDate.slice(0, 7))) / 100) * 100
    : null
  const change = yearChange(valid)
  const address = b ? addresses(b) : null
  // 둘째 줄: 용적률과 세대당 주차. 값이 있는 것만
  const extras = b
    ? [
        b.floorAreaRatio != null ? `용적률 ${b.floorAreaRatio}%` : null,
        b.parkingCount != null && b.householdCount ? `세대당 주차 ${(b.parkingCount / b.householdCount).toFixed(2)}대` : null,
      ].filter((v): v is string => v != null)
    : []

  return (
    <>
      <aside className="mp-panel" ref={panelRef} onScroll={updateBar}>
        {building.isPending && <div className="empty-box">단지 정보를 불러오는 중입니다.</div>}
        {building.isError && (
          <div className="p-head">
            <div className="empty-box" style={{ flex: 1 }}>
              단지 정보를 불러오지 못했습니다.
            </div>
            <button className="close" aria-label="닫기" onClick={onClose}>
              <CloseIcon />
            </button>
          </div>
        )}
        {b && (
          <>
            {/* 1. 건물명 */}
            <div className="p-head">
              <div>
                <div className="p-name">{b.name}</div>
                <div className="p-sub">{address?.jibun}</div>
                {address?.road && <div className="p-sub road">{address.road}</div>}
              </div>
              <button className="close" aria-label="닫기" onClick={onClose}>
                <CloseIcon />
              </button>
            </div>

            {/* 2. 간단한 기본 정보 */}
            <div className="facts">
              <div>{summary(b).join(' · ')}</div>
              {extras.length > 0 && <div className="sub">{extras.join(' · ')}</div>}
            </div>

            {/* 3. 평형별 · 거래 유형별 실거래가 추이 */}
            <h3>실거래가</h3>
            <div className="deal-row">
              <div className="types">
                <button className="on">매매</button>
                <button disabled>전월세</button>
              </div>
              {selectedArea != null && (
                <select aria-label="전용면적" value={selectedArea} onChange={(e) => onAreaChange(Number(e.target.value))}>
                  {b.exclusiveAreas.map((a) => (
                    <option key={a} value={a}>
                      {pyOf(a)}평 · 전용 {a}㎡
                    </option>
                  ))}
                </select>
              )}
            </div>
            {tradesQuery.isPending && <div className="empty-box">거래를 불러오는 중입니다.</div>}
            {tradesQuery.isError && <div className="empty-box">거래를 불러오지 못했습니다.</div>}
            {tradesQuery.data &&
              (last && monthAverage != null ? (
                <>
                  <div className="answer">
                    <div className="label">월 평균 실거래가</div>
                    <div className="price">{formatAmount(monthAverage)}</div>
                    {change != null && (
                      <div className="meta">
                        1년 전보다{' '}
                        <span className={change >= 0 ? 'up' : 'down'}>
                          {change >= 0 ? '+' : ''}
                          {change.toFixed(1)}%
                        </span>
                      </div>
                    )}
                  </div>
                  <div style={{ marginTop: 14 }}>
                    <TradeChart key={`${buildingId}-${selectedArea}`} trades={trades} />
                  </div>
                  <div className="history">
                    <div className="history-title">
                      실거래 내역 <span>{trades.length.toLocaleString('ko-KR')}건</span>
                    </div>
                    <table className="hist">
                      <thead>
                        <tr>
                          <th>계약일</th>
                          <th>면적</th>
                          <th>층</th>
                          <th>가격</th>
                        </tr>
                      </thead>
                      <tbody>
                        {trades.slice(0, shown).map((t) => (
                          <tr key={t.id} className={t.isCanceled ? 'cancel' : ''}>
                            <td className="k">
                              {formatDate(t.dealDate)}
                              {t.isCanceled && <span className="tag">해제</span>}
                            </td>
                            <td>{t.exclusiveArea}㎡</td>
                            <td>{t.floor == null ? '-' : `${t.floor}층`}</td>
                            <td className="v">{formatAmount(t.dealAmount)}</td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                    {trades.length > shown && (
                      <button className="more" onClick={() => setMore({ key: listKey, shown: shown + 10 })}>
                        더 보기 ({shown} / {trades.length.toLocaleString('ko-KR')})
                      </button>
                    )}
                  </div>
                </>
              ) : (
                <div className="empty-box">
                  {selectedArea == null ? '거래가 없습니다.' : `전용 ${selectedArea}㎡는 거래가 없습니다.`}
                </div>
              ))}

            {/* 4. 건물 상세 정보 */}
            <h3>단지 상세 정보</h3>
            <table>
              <tbody>
                <tr>
                  <td className="k">사용승인일</td>
                  <td className="v">{b.approvedDate ? formatDate(b.approvedDate) : '-'}</td>
                </tr>
                <tr>
                  <td className="k">세대수 · 동수</td>
                  <td className="v">
                    {count(b.householdCount, '세대')} · {count(b.dongCount, '동')}
                  </td>
                </tr>
                <tr>
                  <td className="k">주차대수</td>
                  <td className="v">{count(b.parkingCount, '대')}</td>
                </tr>
                <tr>
                  <td className="k">용적률</td>
                  <td className="v">{b.floorAreaRatio == null ? '-' : `${b.floorAreaRatio}%`}</td>
                </tr>
              </tbody>
            </table>

            {/* 5. 부가 정보 / 6. 호재 (항목 미정) */}
            <h3>주변 정보</h3>
            <div className="todo">학군 · 교통 · 병원 · 편의시설 (항목 미정)</div>
            <h3>호재 · 관련 정보</h3>
            <div className="todo">항목 미정</div>
          </>
        )}
      </aside>
      <div className="mp-sb" ref={barRef} hidden />
    </>
  )
}
