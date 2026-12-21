import { useQuery } from '@tanstack/react-query'
import { useEffect, useLayoutEffect, useRef, useState } from 'react'
import { fetchBuilding, fetchRecentTrades } from '../api/client'
import { formatAmount, formatDate } from '../format'
import { groupAreas, PY, pyOf, SIMILAR_AREA } from '../mapUtil'
import type { BuildingDetail, Trade } from '../types'
import { TradeChart } from './TradeChart'

/** 패널이 한 번에 받아 오는 거래 수. 백엔드 상한과 같다 */
const TRADE_LIMIT = 1000

const count = (value: number | null | undefined, unit = '') => (value == null ? '-' : `${value.toLocaleString('ko-KR')}${unit}`)
const average = (list: Trade[]) => list.reduce((sum, t) => sum + t.dealAmount, 0) / list.length

/** 전용면적을 소수 둘째 자리까지만 적는다 (59.8848 → 59.88, 84.9 → 84.9) */
const areaText = (area: number) => String(Math.round(area * 100) / 100)

/** 지번 주소와 도로명 주소. 둘 다 시도부터 적는다 (예: 서울특별시 서초구 반포동 10). 도로명이 없으면 null */
function addresses(b: BuildingDetail): { jibun: string; road: string | null } {
  const region = b.regionName ?? ''
  return {
    jibun: [region, b.legalDongName, b.jibun].filter(Boolean).join(' '),
    road: b.roadAddress ? [region, b.roadAddress].filter(Boolean).join(' ') : null,
  }
}

/** 주소 아래 한 줄 요약: 세대수 | 준공(연차). 값이 없는 항목은 뺀다 */
function summary(b: BuildingDetail): string[] {
  const year = b.approvedDate ? Number(b.approvedDate.slice(0, 4)) : b.buildYear
  const built = b.approvedDate ? `${year}년 ${Number(b.approvedDate.slice(5, 7))}월` : b.buildYear != null ? `${b.buildYear}년` : null
  return [
    b.householdCount != null ? `${b.householdCount.toLocaleString('ko-KR')}세대` : null,
    built && year != null ? `${built}(${new Date().getFullYear() - year + 1}년차)` : null,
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

/** 지도 왼쪽의 단지 상세 패널: 건물명과 주소·요약 → 실거래가 → 단지 상세 정보 → 주변 정보 → 호재 */
export function BuildingPanel({ buildingId, area, onAreaChange, onClose }: Props) {
  const building = useQuery({ queryKey: ['building', buildingId], queryFn: () => fetchBuilding(buildingId) })
  const tradesQuery = useQuery({
    queryKey: ['trades', buildingId, TRADE_LIMIT],
    queryFn: () => fetchRecentTrades(buildingId, TRADE_LIMIT),
  })
  const [more, setMore] = useState({ key: '', shown: 5 })
  // 타입만 다른 같은 평형(84.9 · 84.99 …)을 하나로 본다. 끄면 전용면적마다 따로 본다
  const [grouped, setGrouped] = useState(true)
  // 면적 선택 목록이 열려 있는지
  const [picking, setPicking] = useState(false)
  const pickRef = useRef<HTMLDivElement>(null)
  const panelRef = useRef<HTMLElement>(null)
  const barRef = useRef<HTMLDivElement>(null)

  const b = building.data
  const selectedArea = area ?? b?.exclusiveAreas[0] ?? null
  // 실거래 내역은 5건만 먼저 보여 주고, 단지나 면적이 바뀌면 다시 5건부터
  const listKey = `${buildingId}-${selectedArea}-${grouped}`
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
  // 면적 선택 목록은 바깥을 누르거나 Esc 를 누르면 닫는다
  useEffect(() => {
    if (!picking) return
    const onDown = (e: MouseEvent) => {
      if (!pickRef.current?.contains(e.target as Node)) setPicking(false)
    }
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') setPicking(false)
    }
    document.addEventListener('mousedown', onDown)
    document.addEventListener('keydown', onKey)
    return () => {
      document.removeEventListener('mousedown', onDown)
      document.removeEventListener('keydown', onKey)
    }
  }, [picking])

  // 고를 수 있는 평형 목록. 묶어 볼 때는 비슷한 면적 묶음, 아니면 면적 하나씩
  const similar = groupAreas(b?.exclusiveAreas ?? [], (a) => a)
  const choices = grouped ? similar : (b?.exclusiveAreas ?? []).map((a) => [a])
  const current = choices.find((g) => selectedArea != null && g.includes(selectedArea)) ?? null
  // 묶어 볼 때는 소수점 아래를 버린 값 하나로 적는다 (84.51~84.87 → 84). 묶음끼리는 1㎡ 이상 떨어져 있어 겹치지 않는다
  const areaLabel = (g: number[]) => (grouped ? `${Math.floor(g[0])}㎡` : `${areaText(g[0])}㎡`)
  // 대장의 평형을 실거래 전용면적 중 가장 가까운 것(1㎡ 미만)에 붙인다. 두 자료의 전용면적은 소수점 아래가 조금 다르다
  const typesByArea = new Map<number, BuildingDetail['areaTypes']>()
  for (const type of b?.areaTypes ?? []) {
    let nearest: number | null = null
    for (const a of b?.exclusiveAreas ?? []) {
      const gap = Math.abs(a - type.exclusiveArea)
      if (gap < SIMILAR_AREA && (nearest == null || gap < Math.abs(nearest - type.exclusiveArea))) nearest = a
    }
    if (nearest != null) typesByArea.set(nearest, [...(typesByArea.get(nearest) ?? []), type])
  }
  const typesOf = (g: number[]) => g.flatMap((a) => typesByArea.get(a) ?? [])
  const householdsOf = (g: number[]) => typesOf(g).reduce((sum, type) => sum + type.householdCount, 0)
  // 평수는 세대가 가장 많은 타입의 공급면적으로 내고, 대장에 공급면적이 없으면 전용면적으로 어림한다
  const pyeongOf = (g: number[]) => {
    const main = typesOf(g)
      .filter((type) => type.supplyArea != null)
      .sort((x, y) => y.householdCount - x.householdCount)[0]
    return main ? Math.round(main.supplyArea! / PY) : pyOf(g[0])
  }
  const choiceLabel = (g: number[]) => `${pyeongOf(g)}평 · 전용 ${areaLabel(g)}`
  const trades = (tradesQuery.data ?? []).filter((t) => current?.includes(t.exclusiveArea))
  const valid = trades.filter((t) => !t.isCanceled)
  const last = valid[0]
  // 가장 최근에 거래가 있었던 달의 평균 (해제 거래 제외, 100만원 단위 반올림)
  const monthAverage = last
    ? Math.round(average(valid.filter((t) => t.dealDate.slice(0, 7) === last.dealDate.slice(0, 7))) / 100) * 100
    : null
  const change = yearChange(valid)
  const address = b ? addresses(b) : null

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
                <div className="p-addr">{address?.jibun}</div>
                {summary(b).length > 0 && <div className="p-sub">{summary(b).join(' | ')}</div>}
              </div>
              <button className="close" aria-label="닫기" onClick={onClose}>
                <CloseIcon />
              </button>
            </div>

            {/* 3. 평형별 · 거래 유형별 실거래가 추이 */}
            <h3>실거래가</h3>
            <div className="deal-row">
              <div className="types">
                <button className="on">매매</button>
                <button disabled>전월세</button>
              </div>
              {current && (
                <div className="area-pick" ref={pickRef}>
                  <button className="area-btn" aria-haspopup="listbox" aria-expanded={picking} onClick={() => setPicking(!picking)}>
                    {choiceLabel(current)}
                    <svg width="10" height="6" viewBox="0 0 10 6" aria-hidden="true">
                      <path d={picking ? 'M1 5l4-4 4 4' : 'M1 1l4 4 4-4'} fill="none" stroke="currentColor" strokeWidth="1.6" strokeLinecap="round" strokeLinejoin="round" />
                    </svg>
                  </button>
                  {picking && (
                    <div className="area-pop" role="listbox" aria-label="전용면적">
                      {similar.some((g) => g.length > 1) && (
                        <label className="similar">
                          <input type="checkbox" checked={grouped} onChange={(e) => setGrouped(e.target.checked)} />
                          유사면적 묶기
                        </label>
                      )}
                      {choices.map((g) => (
                        <button
                          key={g[0]}
                          role="option"
                          aria-selected={g === current}
                          className={g === current ? 'on' : ''}
                          onClick={() => {
                            onAreaChange(g[0])
                            setPicking(false)
                          }}
                        >
                          {choiceLabel(g)}
                          {householdsOf(g) > 0 && <small>{householdsOf(g).toLocaleString()}세대</small>}
                        </button>
                      ))}
                    </div>
                  )}
                </div>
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
                    <TradeChart key={listKey} trades={trades} />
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
                            <td>{areaText(t.exclusiveArea)}㎡</td>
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
                  {current == null ? '거래가 없습니다.' : `전용 ${areaLabel(current)}는 거래가 없습니다.`}
                </div>
              ))}

            {/* 4. 건물 상세 정보 */}
            <h3>단지 상세 정보</h3>
            <table>
              <tbody>
                <tr>
                  <td className="k">도로명 주소</td>
                  <td className="v">{address?.road ?? '-'}</td>
                </tr>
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
                  <td className="k">용적률 · 건폐율</td>
                  <td className="v">
                    {b.floorAreaRatio == null ? '-' : `${b.floorAreaRatio}%`} · {b.buildingCoverageRatio == null ? '-' : `${b.buildingCoverageRatio}%`}
                  </td>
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
