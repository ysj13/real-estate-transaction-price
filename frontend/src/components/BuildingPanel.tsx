import { useQuery } from '@tanstack/react-query'
import { Fragment, useEffect, useLayoutEffect, useMemo, useRef, useState } from 'react'
import { ApiError, fetchBuilding, fetchNearby, fetchRents, fetchSales } from '../api/client'
import { buildingLabel, dongAndJibun, formatAmount, formatDate, formatMonthDay, roundToMillion, walkMinutes, yearMonthOf } from '../format'
import { DEAL_KINDS, groupAreas, mostDealtArea, openingKind, pyOfTypes, SIMILAR_AREA } from '../mapUtil'
import { subwayLineColor, subwayLineInk } from '../subwayLines'
import type { BuildingDetail, DealKind, Rent, Sale } from '../types'
import { useIsMobile } from '../useIsMobile'
import { BottomSheet } from './BottomSheet'
import { DataSourcesButton } from './DataSources'
import { Segmented } from './Segmented'
import { StreetPhoto } from './StreetPhoto'
import { TradeChart } from './TradeChart'

/** 주변 지하철역으로 보여 주는 걷는 시간의 상한(분). 이보다 가까운 역만 보여 준다 */
const MAX_WALK_MINUTES = 10

const count = (value: number | null, unit = '') => (value == null ? '-' : `${value.toLocaleString('ko-KR')}${unit}`)
const average = (list: Sale[]) => list.reduce((sum, t) => sum + t.dealAmount, 0) / list.length

/** 실거래가에서 고르는 거래 유형 */
const DEAL_TABS = DEAL_KINDS.map(({ kind, label }): [DealKind, string] => [kind, label])

/** 화면의 거래 한 줄. 전세·월세는 보증금을 dealAmount 자리에 넣어 매매와 같은 그래프·목록을 쓴다 */
interface Deal extends Sale {
  /** 월세 (만원). 월세 거래에만 있다 */
  monthlyRent?: number
  /** 갱신 계약에 붙이는 글: '갱신', 갱신요구권을 썼으면 '갱신권 사용'. 전세·월세에만 있다 */
  renewalNote?: string
}

function dealOf(rent: Rent): Deal {
  return {
    id: rent.id,
    complexName: rent.complexName,
    dealDate: rent.dealDate,
    exclusiveArea: rent.exclusiveArea,
    floor: rent.floor,
    dealAmount: rent.deposit,
    isCanceled: false,
    monthlyRent: rent.monthlyRent || undefined,
    renewalNote: rent.usedRenewalRight ? '갱신권 사용' : rent.contractType === '갱신' ? '갱신' : undefined,
  }
}

/** 전용면적을 소수 둘째 자리까지만 적는다 (59.8848 → 59.88, 84.9 → 84.9) */
const areaText = (area: number) => String(Math.round(area * 100) / 100)

/** 지번 주소. 시도부터 적는다 (예: 서울특별시 서초구 반포동 10). 도로명 주소는 받은 값이 이미 시도부터 적혀 있어 그대로 보여 준다 */
function jibunAddress(b: BuildingDetail): string {
  return [b.regionName, dongAndJibun(b)].filter(Boolean).join(' ')
}

/** 주소 아래 한 줄 요약: 세대수 | 준공(연차). 준공은 사용승인일로 적는다. 값이 없는 항목은 뺀다 */
function summary(b: BuildingDetail): string[] {
  const approved = b.approvedDate ? { year: Number(b.approvedDate.slice(0, 4)), month: Number(b.approvedDate.slice(5, 7)) } : null
  return [
    b.householdCount != null ? `${b.householdCount.toLocaleString('ko-KR')}세대` : null,
    approved ? `${approved.year}년 ${approved.month}월(${new Date().getFullYear() - approved.year + 1}년차)` : null,
  ].filter((v): v is string => v != null)
}

/** 가장 최근 달 평균이 12개월 전(없으면 그 앞뒤 2개월 안) 평균보다 얼마나 달라졌는지: 금액(만원)과 비율(%). 없으면 null. valid 는 최신순 */
function yearChange(valid: Sale[]): { amount: number; percent: number } | null {
  if (!valid.length) return null
  const byMonth = new Map<string, Sale[]>()
  valid.forEach((t) => {
    const ym = t.dealDate.slice(0, 7)
    byMonth.set(ym, [...(byMonth.get(ym) ?? []), t])
  })
  const [year, month] = valid[0].dealDate.slice(0, 7).split('-').map(Number)
  const now = average(byMonth.get(valid[0].dealDate.slice(0, 7))!)
  for (const back of [12, 11, 13, 10, 14]) {
    const before = byMonth.get(yearMonthOf(new Date(year, month - 1 - back, 1)))
    if (before) return { amount: now - average(before), percent: ((now - average(before)) / average(before)) * 100 }
  }
  return null
}

/** 오늘부터 거꾸로 1년 안의 거래 중 가장 비싼 것. 값이 같으면 최근 것. 없으면 undefined. valid 는 최신순 */
function yearHighOf(valid: Deal[]): Deal | undefined {
  const now = new Date()
  const yearAgo = `${now.getFullYear() - 1}-${String(now.getMonth() + 1).padStart(2, '0')}-${String(now.getDate()).padStart(2, '0')}`
  return valid.filter((t) => t.dealDate >= yearAgo).reduce<Deal | undefined>((high, t) => (high && high.dealAmount >= t.dealAmount ? high : t), undefined)
}

interface AreaChoice {
  areas: number[]
  /** '84㎡' */
  areaLabel: string
  /** '34평 · 전용 84㎡' */
  label: string
  /** 대장의 세대수. 모르거나 대장의 평형이 실거래와 맞지 않으면 0 이고 적지 않는다 */
  households: number
}

/** 고를 수 있는 평형 목록. 묶어 볼 때는 비슷한 면적 묶음, 아니면 면적 하나씩 */
function areaChoices(exclusiveAreas: number[], b: BuildingDetail | undefined, grouped: boolean): AreaChoice[] {
  const areaTypes = b?.areaTypes ?? []
  const groups = grouped ? groupAreas(exclusiveAreas, (a) => a) : exclusiveAreas.map((a) => [a])
  // 대장의 평형을 실거래 전용면적 중 가장 가까운 것(1㎡ 미만)에 붙인다. 두 자료의 전용면적은 소수점 아래가 조금 다르다.
  // 1㎡ 기준은 백엔드 BuildingService.matchesTrades 와 같아야 한다
  const typesByArea = new Map<number, BuildingDetail['areaTypes']>()
  for (const type of areaTypes) {
    let nearest: number | null = null
    for (const a of exclusiveAreas) {
      const gap = Math.abs(a - type.exclusiveArea)
      if (gap < SIMILAR_AREA && (nearest == null || gap < Math.abs(nearest - type.exclusiveArea))) nearest = a
    }
    if (nearest != null) typesByArea.set(nearest, [...(typesByArea.get(nearest) ?? []), type])
  }
  return groups.map((areas) => {
    const types = areas.flatMap((a) => typesByArea.get(a) ?? [])
    // 묶어 볼 때의 평수는 묶음에 맞는 평형을 모두 보고 낸다. 마커와 같은 규칙이다 (pyOfTypes)
    const typesForPy = grouped ? areaTypes.filter((type) => areas.some((a) => Math.abs(a - type.exclusiveArea) < SIMILAR_AREA)) : types
    // 묶어 볼 때는 소수점 아래를 버린 값 하나로 적는다 (84.51~84.87 → 84). 묶음끼리는 1㎡ 이상 떨어져 있어 겹치지 않는다
    const areaLabel = grouped ? `${Math.floor(areas[0])}㎡` : `${areaText(areas[0])}㎡`
    return {
      areas,
      areaLabel,
      label: `${pyOfTypes(areas, typesForPy)}평 · 전용 ${areaLabel}`,
      households: b?.areaTypesMatchTrades ? types.reduce((sum, type) => sum + type.householdCount, 0) : 0,
    }
  })
}

interface Props {
  buildingId: number
  /** 지도에서 고른 거래 유형들. 실거래가가 이 중 마커에 적힌 유형의 탭으로 열린다. 첫 번째가 바뀌면 패널을 새로 열어 따라가게 한다 (MapPage 의 key) */
  dealKinds: DealKind[]
  /** 보여 줄 전용면적. 없거나 이 단지에 없는 면적이면 거래가 가장 많은 평형 */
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

/** 폰 폭에서 닫기 대신 보이는 뒤로 가기 화살표 */
function BackIcon() {
  return (
    <svg width="22" height="22" viewBox="0 0 22 22" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
      <path d="M13.5 4.5L7 11l6.5 6.5" />
    </svg>
  )
}

/**
 * 지도 왼쪽의 단지 상세 패널: 건물명과 주소·요약 → 실거래가 → 단지 상세 정보 → 주변 정보.
 * 폰 폭에서는 화면을 다 덮고, 닫기 대신 맨 위의 뒤로 가기로 빠져나간다 (모양은 MapPage.css 가 바꾼다)
 */
export function BuildingPanel({ buildingId, dealKinds, area, onAreaChange, onClose }: Props) {
  const building = useQuery({ queryKey: ['building', buildingId], queryFn: () => fetchBuilding(buildingId) })
  const salesQuery = useQuery({
    queryKey: ['sales', buildingId],
    queryFn: () => fetchSales(buildingId),
  })
  // 전세·월세는 매매 탭을 볼 때도 받는다. 거래가 없는 탭을 흐리게 적고, 매매가 없는 단지를 거래가 있는 탭으로 열려면 있어야 한다
  const rentsQuery = useQuery({
    queryKey: ['rents', buildingId],
    queryFn: () => fetchRents(buildingId),
  })
  // 패널에서 고른 탭. 탭을 누른 것은 다른 건물로 옮겨 가도 이어지고(buildingId 가 없다), 평형만 바꾼 것은 그 건물에서만 보던 탭에 머문다.
  // 고르지 않았으면 openingKind 가 정한다
  const [picked, setPicked] = useState<{ kind: DealKind; buildingId?: number } | null>(null)
  const nearbyQuery = useQuery({
    queryKey: ['nearby', buildingId],
    queryFn: () => fetchNearby(buildingId),
  })
  /** 걸어서 MAX_WALK_MINUTES 분 미만인 역만 보여 준다. 아직 받지 못했으면 undefined */
  const walkableStations = nearbyQuery.data?.subwayStations.filter((station) => walkMinutes(station.distanceMeters) < MAX_WALK_MINUTES)
  const [more, setMore] = useState({ key: '', shown: 5 })
  // 타입만 다른 같은 평형(84.9 · 84.99 …)을 하나로 본다. 끄면 전용면적마다 따로 본다
  const [grouped, setGrouped] = useState(true)
  // 면적 선택 목록이 열려 있는지
  const [picking, setPicking] = useState(false)
  /** 폰 폭인가. 면적 선택 목록을 단추 아래가 아니라 아래 시트로 띄운다 */
  const mobile = useIsMobile()
  const pickRef = useRef<HTMLDivElement>(null)
  const panelRef = useRef<HTMLElement>(null)
  const barRef = useRef<HTMLDivElement>(null)

  const b = building.data
  // 거래 유형마다의 거래 전부 (최신순). 아직 받지 못했으면 undefined
  const dealsOf = useMemo<Record<DealKind, Deal[] | undefined>>(
    () => ({
      SALE: salesQuery.data,
      JEONSE: rentsQuery.data?.filter((r) => r.monthlyRent === 0).map(dealOf),
      MONTHLY_RENT: rentsQuery.data?.filter((r) => r.monthlyRent !== 0).map(dealOf),
    }),
    [salesQuery.data, rentsQuery.data],
  )
  // 그중 해제되지 않은 것. 마커처럼 해제 거래는 세지 않는다. 해제는 매매에만 있다
  const validOf = useMemo(() => ({ ...dealsOf, SALE: dealsOf.SALE?.filter((d) => !d.isCanceled) }), [dealsOf])
  // 여는 면적. 주소에 없으면(검색으로 열었거나 거래가 없는 단지) 마커처럼 지도에서 고른 유형들의 거래를 합쳐 가장 많은 평형이다. 거래를 다 받기 전에는 정할 수 없어 undefined 로 둔다.
  // 다른 평형이 먼저 비쳤다가 바뀌지 않게 한다
  const mapDeals = dealKinds.map((k) => validOf[k])
  const openArea = area ?? (mapDeals.every((list) => list != null) ? mostDealtArea(mapDeals.flat()) : undefined)
  const pickedKind = picked && (picked.buildingId ?? buildingId) === buildingId ? picked.kind : null
  /** 보고 있는 탭 */
  const kind = pickedKind ?? (openArea === undefined ? dealKinds[0] : openingKind(dealKinds, validOf, openArea))
  const dealsQuery = kind === 'SALE' ? salesQuery : rentsQuery
  // 이 탭의 거래 전부. 아직 받지 못했거나 열 면적을 정하지 못했으면 undefined
  const deals = openArea === undefined && !salesQuery.isError && !rentsQuery.isError ? undefined : dealsOf[kind]
  // 고를 수 있는 전용면적. 매매는 건물 정보에 든 것, 전세·월세는 그 거래에 나온 것 (매매가 없는 임대 단지도 있다)
  const exclusiveAreas = kind === 'SALE' ? (b?.exclusiveAreas ?? []) : [...new Set((deals ?? []).map((d) => d.exclusiveArea))].sort((x, y) => x - y)
  // 면적 목록을 받은 뒤에는 거기 없는 면적을 없는 값으로 본다
  const loaded = kind === 'SALE' ? b != null : deals != null
  // 지도는 고른 거래 유형들을 합쳐 평형의 대표 면적을 정하므로, 이 탭의 거래에는 그 면적이 없고 같은 평형의 다른 면적만 있을 수 있다. 그때는 그 평형(1㎡ 미만 차이)의 면적으로 연다
  const sameType = openArea == null ? undefined : (exclusiveAreas.find((a) => a === openArea) ?? exclusiveAreas.find((a) => Math.abs(a - openArea) < SIMILAR_AREA))
  // 여는 평형이 이 탭에 없으면 이 탭에서 거래가 가장 많은 평형을 연다
  const defaultArea = deals && (mostDealtArea(validOf[kind] ?? []) ?? exclusiveAreas[0])
  const selectedArea = (openArea != null && !loaded ? openArea : (sameType ?? defaultArea)) ?? null
  // 실거래 내역은 5건만 먼저 보여 주고, 단지나 거래 유형이나 면적이 바뀌면 다시 5건부터
  const listKey = `${buildingId}-${kind}-${selectedArea}-${grouped}`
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

  /** 거래가 없는 유형들. 아직 받지 못한 유형은 넣지 않는다 */
  const noDealKinds = DEAL_KINDS.map((d) => d.kind).filter((k) => validOf[k]?.length === 0)
  const choices = areaChoices(exclusiveAreas, b, grouped)
  const current = choices.find((c) => selectedArea != null && c.areas.includes(selectedArea)) ?? null
  const trades = (deals ?? []).filter((t) => current?.areas.includes(t.exclusiveArea))
  // 한 건물로 묶인 단지가 여럿이면 거래마다 어느 단지의 거래인지 적는다. 단지명이 한 가지뿐이면 적지 않는다
  const showsComplexName = new Set((deals ?? []).map((t) => t.complexName).filter(Boolean)).size > 1
  const valid = trades.filter((t) => !t.isCanceled)
  const last = valid[0]
  // 가장 최근에 거래가 있었던 달의 평균 (해제 거래 제외, 100만원 단위 반올림)
  const monthAverage = last ? roundToMillion(average(valid.filter((t) => t.dealDate.slice(0, 7) === last.dealDate.slice(0, 7)))) : null
  const change = yearChange(valid)
  // 가장 최근 달과 그 달의 거래 수. 대표 숫자가 언제의 몇 건인지 알린다
  const lastMonth = last?.dealDate.slice(0, 7)
  const lastMonthCount = valid.filter((t) => t.dealDate.slice(0, 7) === lastMonth).length
  // 월세는 값이 둘이라 1년 최고를 꼽지 않는다
  const yearHigh = kind === 'MONTHLY_RENT' ? undefined : yearHighOf(valid)

  /** 면적 선택 목록의 내용: 유사면적 묶기와 평형들 */
  const areaOptions = b && (
    <>
      {groupAreas(exclusiveAreas, (a) => a).some((g) => g.length > 1) && (
        <label className="similar">
          <input type="checkbox" checked={grouped} onChange={(e) => setGrouped(e.target.checked)} />
          유사면적 묶기
        </label>
      )}
      {choices.map((c) => (
        <button
          key={c.areas[0]}
          role="option"
          aria-selected={c === current}
          className={c === current ? 'on' : ''}
          onClick={() => {
            onAreaChange(c.areas[0])
            if (pickedKind == null) setPicked({ kind, buildingId })
            setPicking(false)
          }}
        >
          {c.label}
          {c.households > 0 && <small>{c.households.toLocaleString()}세대</small>}
        </button>
      ))}
    </>
  )

  /** 머리글: 건물명, 주소, 한 줄 요약, 닫기 */
  const head = b && (
    <div className="p-head">
      <div>
        <div className="p-name">{buildingLabel(b)}</div>
        <div className="p-addr">{jibunAddress(b)}</div>
        {summary(b).length > 0 && <div className="p-sub">{summary(b).join(' | ')}</div>}
      </div>
      <button className="close" aria-label="닫기" onClick={onClose}>
        <CloseIcon />
      </button>
    </div>
  )

  return (
    <>
      <aside className="mp-panel" ref={panelRef} onScroll={updateBar}>
        <div className="p-bar">
          <button aria-label="지도로 돌아가기" onClick={onClose}>
            <BackIcon />
            지도
          </button>
        </div>
        {building.isPending && (
          // 받는 동안에는 패널의 배치를 회색 덩어리로 먼저 보여 준다: 사진, 이름·주소·요약, 실거래가의 탭·가격·그래프
          <div className="p-skeleton" role="status" aria-label="정보를 불러오는 중입니다">
            <i className="hero" />
            <i className="title" />
            <i className="line" />
            <i className="line short" />
            <i className="tabs" />
            <i className="price" />
            <i className="chart" />
          </div>
        )}
        {building.isError && (
          <div className="p-notice">
            <button className="close" aria-label="닫기" onClick={onClose}>
              <CloseIcon />
            </button>
            {/* 없는 단지는 다시 받아도 나오지 않으므로 지도로 돌려보내고, 그 밖의 실패는 다시 받아 보게 한다 */}
            {building.error instanceof ApiError && building.error.status === 404 ? (
              <>
                <strong>정보를 찾을 수 없습니다</strong>
                <p>주소가 잘못됐거나 없어진 곳입니다.</p>
                <button className="more" onClick={onClose}>
                  지도에서 찾아보기
                </button>
              </>
            ) : (
              <>
                <strong>정보를 불러오지 못했습니다</strong>
                <p>잠시 후 다시 시도해 주세요.</p>
                <button className="more" onClick={() => void building.refetch()}>
                  다시 시도
                </button>
              </>
            )}
          </div>
        )}
        {b && (
          // 단지가 바뀌면 내용을 새로 올려 서서히 나타나게 한다
          <div className="rise" key={b.id}>
            {/* 1. 건물명. 좌표가 있으면 거리뷰 사진 위에 얹는다 */}
            {b.latitude != null && b.longitude != null ? (
              <StreetPhoto latitude={b.latitude} longitude={b.longitude}>
                {head}
              </StreetPhoto>
            ) : (
              head
            )}

            {/* 2. 평형별 · 거래 유형별 실거래가 추이 */}
            <h3>실거래가</h3>
            <div className="deal-row">
              <Segmented className="types" options={DEAL_TABS} value={kind} onChange={(next) => setPicked({ kind: next })} none={noDealKinds} />
              {current && (
                <div className="area-pick" ref={pickRef}>
                  <button className="area-btn" aria-haspopup="listbox" aria-expanded={picking} onClick={() => setPicking(!picking)}>
                    {current.label}
                    <svg width="10" height="6" viewBox="0 0 10 6" aria-hidden="true">
                      <path d={picking ? 'M1 5l4-4 4 4' : 'M1 1l4 4 4-4'} fill="none" stroke="currentColor" strokeWidth="1.6" strokeLinecap="round" strokeLinejoin="round" />
                    </svg>
                  </button>
                  {picking &&
                    (mobile ? (
                      <BottomSheet dim onClose={() => setPicking(false)}>
                        <div className="sheet-title">전용면적</div>
                        <div className="area-list" role="listbox" aria-label="전용면적">
                          {areaOptions}
                        </div>
                      </BottomSheet>
                    ) : (
                      <div className="area-pop" role="listbox" aria-label="전용면적">
                        {areaOptions}
                      </div>
                    ))}
                </div>
              )}
            </div>
            {/* 거래 유형이나 면적이 바뀌면 아래 내용을 새로 올려 서서히 나타나게 한다 */}
            <div className="rise" key={listKey}>
              {!deals && !dealsQuery.isError && <div className="empty-box">거래를 불러오는 중입니다.</div>}
              {dealsQuery.isError && <div className="empty-box">거래를 불러오지 못했습니다.</div>}
              {deals &&
                (last && monthAverage != null ? (
                  <>
                    {/* 월세는 보증금과 월세 두 값이라 평균과 그래프를 내지 않고 내역만 보여 준다 */}
                    {kind !== 'MONTHLY_RENT' && (
                      <>
                        <div className="answer">
                          <div className="label">
                            {lastMonth!.replace('-', '.')} 평균 {kind === 'SALE' ? '실거래가' : '전세 보증금'} · {lastMonthCount}건
                          </div>
                          <div className="price">{formatAmount(monthAverage)}</div>
                          {change != null && (
                            <div className="meta">
                              1년 전보다{' '}
                              <span className={change.amount >= 0 ? 'up' : 'down'}>
                                {change.amount >= 0 ? '▲' : '▼'} {formatAmount(roundToMillion(Math.abs(change.amount)))} ({change.amount >= 0 ? '+' : ''}
                                {change.percent.toFixed(1)}%)
                              </span>
                            </div>
                          )}
                        </div>
                        <div style={{ marginTop: 14 }}>
                          <TradeChart trades={trades} />
                        </div>
                      </>
                    )}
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
                            <th>{kind === 'SALE' ? '가격' : kind === 'JEONSE' ? '보증금' : '보증금 / 월세'}</th>
                          </tr>
                        </thead>
                        <tbody>
                          {/* 더 보기로 새로 붙는 줄(처음 5건 뒤)은 서서히 나타난다. 처음 5건은 위의 틀과 함께 나타난다 */}
                          {trades.slice(0, shown).map((t, i) => (
                            <Fragment key={t.id}>
                              {/* 연도가 바뀌는 자리마다 연도 띠를 넣고, 날짜에는 월과 일만 적는다 */}
                              {t.dealDate.slice(0, 4) !== trades[i - 1]?.dealDate.slice(0, 4) && (
                                <tr className={i >= 5 ? 'year rise' : 'year'}>
                                  <td colSpan={4}>
                                    <div>{t.dealDate.slice(0, 4)}년</div>
                                  </td>
                                </tr>
                              )}
                              <tr className={[t.isCanceled && 'cancel', i >= 5 && 'rise'].filter(Boolean).join(' ')}>
                                <td className="k">
                                  {formatMonthDay(t.dealDate)}
                                  {showsComplexName && t.complexName && <small className="complex">{t.complexName}</small>}
                                </td>
                                <td>{areaText(t.exclusiveArea)}㎡</td>
                                <td>{t.floor == null ? '-' : `${t.floor}층`}</td>
                                <td className="v">
                                  {t.isCanceled && <span className="tag">해제</span>}
                                  {t === yearHigh && <span className="tag high">1년 최고</span>}
                                  {t.renewalNote && <span className="tag">{t.renewalNote}</span>}
                                  <span className="amount">
                                    {formatAmount(t.dealAmount)}
                                    {t.monthlyRent != null && ` / ${formatAmount(t.monthlyRent)}`}
                                  </span>
                                </td>
                              </tr>
                            </Fragment>
                          ))}
                        </tbody>
                      </table>
                      {trades.length > shown && (
                        <button className="more" onClick={() => setMore({ key: listKey, shown: shown + 10 })}>
                          더 보기
                        </button>
                      )}
                    </div>
                  </>
                ) : (
                  <div className="empty-box">{current == null ? `${DEAL_TABS.find(([value]) => value === kind)![1]} 거래가 없습니다.` : `전용 ${current.areaLabel}는 거래가 없습니다.`}</div>
                ))}
            </div>

            {/* 3. 건물 상세 정보 */}
            <h3>단지 상세 정보</h3>
            <table>
              <tbody>
                <tr>
                  <td className="k">도로명 주소</td>
                  <td className="v">{b.roadAddress ?? '-'}</td>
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
                {b.maxFloor != null && (
                  <tr>
                    <td className="k">최고 층수</td>
                    <td className="v">{b.maxFloor}층</td>
                  </tr>
                )}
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

            {/* 4. 주변 정보 */}
            <h3>주변 정보</h3>
            <div className="history-title">
              지하철역 <span>걸어서 {MAX_WALK_MINUTES}분 미만 · 걷는 시간은 직선거리로 어림</span>
            </div>
            {walkableStations &&
              (walkableStations.length > 0 ? (
                <table>
                  <tbody>
                    {walkableStations.map((station) => (
                      <tr key={`${station.name} ${station.lineName}`}>
                        <td className="subway-line-cell">
                          {station.lineName && (
                            <span className="subway-line" style={{ background: subwayLineColor(station.lineName) ?? undefined, color: subwayLineInk(subwayLineColor(station.lineName)) }}>
                              {station.lineName}
                            </span>
                          )}
                        </td>
                        <td className="k">{station.name}</td>
                        <td className="v">
                          {count(station.distanceMeters, 'm')} · 약 {walkMinutes(station.distanceMeters)}분
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              ) : (
                <div className="empty-box">걸어서 {MAX_WALK_MINUTES}분 미만인 지하철역이 없습니다.</div>
              ))}
            {nearbyQuery.isError && <div className="empty-box">지하철역을 불러오지 못했습니다.</div>}

            {/* 폰 폭에서는 패널이 지도 아래쪽의 단추를 덮으므로 여기에도 둔다 */}
            <div className="p-sources">
              <DataSourcesButton />
            </div>
          </div>
        )}
      </aside>
      <div className="mp-sb" ref={barRef} hidden />
    </>
  )
}
