import { keepPreviousData, useQuery } from '@tanstack/react-query'
import { useCallback, useEffect, useMemo, useRef, useState } from 'react'
import { useSearchParams } from 'react-router-dom'
import { fetchBuildingBoundary, fetchMapMarkers, fetchRegionSummaries } from '../api/client'
import type { MapBounds } from '../api/client'
import { BuildingPanel } from '../components/BuildingPanel'
import { loadKakaoMaps } from '../kakaoLoader'
import { type MarkerSize, escapeHtml, layoutMarkers, PY_MAX, pyOf, stat, wonShort } from '../mapUtil'
import type { MarkerStat } from '../mapUtil'
import type { Boundary, MapMarker, RegionUnit } from '../types'
import './MapPage.css'

/** 처음 보여 줄 위치: 강남구 가운데쯤 */
const START_CENTER = { lat: 37.4975, lng: 127.06 }
// 카카오맵 배율(level)은 숫자가 작을수록 확대다 (1 이 가장 확대).
// 3 이하는 단지, 4~7 은 법정동, 8~10 은 시군구, 11 이상은 시도 요약을 그린다. 한 화면에는 한 종류만 그린다
const DONG_LEVEL = 4
const SIGUNGU_LEVEL = 8
const SIDO_LEVEL = 11
/** 지역 마커를 누르면 한 단계 아래가 보이는 이 배율까지 확대한다 */
const REGION_ZOOM_TO: Record<RegionUnit, number> = { SIDO: SIGUNGU_LEVEL + 1, SIGUNGU: DONG_LEVEL + 1, DONG: DONG_LEVEL - 1 }
/** 조회 범위를 이 간격(도)의 눈금에 맞춰 바깥으로 넓힌다. 조금 움직여서는 다시 조회하지 않게 된다 */
const BOUNDS_GRID = 0.02
const START_LEVEL = 3
/** 가장 크게 확대한 배율 */
const MIN_LEVEL = 1
/** 단지를 고르면 적어도 이 배율까지 확대한다 */
const SELECT_LEVEL = DONG_LEVEL - 1
/** 왼쪽 패널이 가리는 너비의 절반. 단지를 열 때 남은 지도 영역 가운데로 밀어 준다 */
const PANEL_SHIFT = 200

// 필터 선택지. 지금 데이터는 아파트 매매뿐이라 나머지는 자리만 잡아 둔다
const HOUSING = [
  { label: '아파트' },
  { label: '오피스텔', todo: true },
  { label: '연립·다세대', todo: true },
]
const DEALS = [{ label: '매매' }, { label: '전세', todo: true }, { label: '월세', todo: true }]
const PY_TICKS = [10, 20, 30, 40, 50, 60]

type FilterKey = 'housing' | 'deal' | 'py'
interface Member {
  marker: MapMarker
  stat: MarkerStat | null
}
interface Placed {
  /** 선택한 단지가 이 마커(묶음)에 들어 있다 */
  selected: boolean
  /** 선택한 단지가 평수 조건 밖일 때 */
  out?: boolean
  /** 다른 가격 마커와 겹쳐서 작은 점으로 그린다 */
  size?: MarkerSize
  members: Member[]
}

const addressOf = (m: MapMarker) => `${m.legalDongName} ${m.jibun ?? ''}`.trim()
/** 지금 화면을 눈금에 맞춰 넓힌 조회 범위 */
function boundsOfMap(map: kakao.maps.Map): MapBounds {
  const bounds = map.getBounds()
  const sw = bounds.getSouthWest()
  const ne = bounds.getNorthEast()
  const down = (v: number) => (Math.floor(v / BOUNDS_GRID) * BOUNDS_GRID).toFixed(2)
  const up = (v: number) => (Math.ceil(v / BOUNDS_GRID) * BOUNDS_GRID).toFixed(2)
  return { swLat: down(sw.getLat()), swLng: down(sw.getLng()), neLat: up(ne.getLat()), neLng: up(ne.getLng()) }
}
const HIGHLIGHT = { strokeColor: '#2563eb', strokeWeight: 3, strokeOpacity: 1, fillColor: '#2563eb', fillOpacity: 0.08 }
const latLng = (m: { latitude: number; longitude: number }) => new kakao.maps.LatLng(m.latitude, m.longitude)
/** GeoJSON 경계([경도, 위도])를 카카오맵 도형으로 바꾼다. 떨어진 땅마다 도형 하나씩 */
const toPolygons = (b: Boundary) =>
  b.coordinates.map(
    (rings) =>
      new kakao.maps.Polygon({ ...HIGHLIGHT, path: rings.map((ring) => ring.map(([lng, lat]) => new kakao.maps.LatLng(lat, lng))) }),
  )

/** 좌표 한 점에 붙는 마커 조각을 만든다. 크기가 없는 틀 안에 내용을 넣어 내용이 스스로 자리를 잡게 한다 */
function overlayElement(html: string, onClick: () => void): HTMLElement {
  const el = document.createElement('div')
  el.className = 'ov'
  el.innerHTML = html
  el.addEventListener('click', onClick)
  return el
}

export function MapPage() {
  /** 지금 배율. 배율이 바뀌면 다시 그린다 */
  const [level, setLevel] = useState(START_LEVEL)
  /** 조회 범위. 지도가 멈출 때마다 바뀐다. 지도를 만들기 전에는 null */
  const [bounds, setBounds] = useState<MapBounds | null>(null)
  /** 단지를 그리는 배율인가. 아니면 조회하지 않는다 */
  const showsBuildings = level < DONG_LEVEL
  // 화면 범위의 단지. 범위가 바뀌어 다시 받는 동안에는 앞서 받은 것을 그대로 보여 준다
  const { data, isFetching, isError } = useQuery({
    queryKey: ['map-markers', bounds],
    queryFn: ({ signal }) => fetchMapMarkers(bounds!, signal),
    enabled: bounds != null && showsBuildings,
    placeholderData: keepPreviousData,
    staleTime: 60_000,
  })
  const markers = useMemo(() => data ?? [], [data])
  // 넓은 배율에서 단지 대신 그리는 지역 요약. 단위마다 한 번만 받아 둔다
  const regionUnit: RegionUnit | null = showsBuildings ? null : level >= SIDO_LEVEL ? 'SIDO' : level >= SIGUNGU_LEVEL ? 'SIGUNGU' : 'DONG'
  const regionQuery = useQuery({
    queryKey: ['region-summaries', regionUnit],
    queryFn: () => fetchRegionSummaries(regionUnit!),
    enabled: regionUnit != null,
    staleTime: Infinity,
  })
  const regions = regionQuery.data
  const byId = useMemo(() => new Map(markers.map((m) => [m.id, m])), [markers])

  const [params, setParams] = useSearchParams()
  const selectedId = params.get('building') ? Number(params.get('building')) : null
  const selectedArea = params.get('area') ? Number(params.get('area')) : null

  const [pyLo, setPyLo] = useState(0)
  const [pyHi, setPyHi] = useState(PY_MAX)
  const [openFilter, setOpenFilter] = useState<FilterKey | null>(null)
  const [word, setWord] = useState('')
  const [showResults, setShowResults] = useState(false)
  const filtering = pyLo > 0 || pyHi < PY_MAX

  /** 지도 준비 상태. 카카오 SDK 를 불러와 지도를 만든 뒤에 ready 가 된다 */
  const [mapState, setMapState] = useState<'loading' | 'ready' | 'failed'>('loading')
  /** 목록이 떠 있는 묶음의 대표 단지 id */
  const [openBundle, setOpenBundle] = useState<number | null>(null)

  const mapEl = useRef<HTMLDivElement>(null)
  const mapRef = useRef<kakao.maps.Map | null>(null)
  /** 지금 지도에 올라가 있는 마커들 / 강조선들 */
  const overlaysRef = useRef<kakao.maps.Overlay[]>([])
  const shapesRef = useRef<kakao.maps.Overlay[]>([])
  /** 지도를 이미 옮겨 준 단지 id. 범위를 다시 조회해도 같은 단지로 또 옮기지 않게 한다 */
  const centeredIdRef = useRef<number | null>(null)

  const clearShapes = useCallback(() => {
    shapesRef.current.forEach((s) => s.setMap(null))
    shapesRef.current = []
  }, [])
  const showShapes = useCallback(
    (shapes: kakao.maps.Overlay[]) => {
      clearShapes()
      shapes.forEach((s) => s.setMap(mapRef.current))
      shapesRef.current = shapes
    },
    [clearShapes],
  )

  /** 단지를 연다. 면적은 지정값 → 지금 평수 범위의 대표 면적 → 전체 대표 면적 순으로 고른다. null 이면 닫는다 */
  const select = useCallback(
    (id: number | null, area?: number) => {
      setOpenBundle(null)
      if (id == null) {
        setParams({}, { replace: true })
        return
      }
      const m = byId.get(id)
      const picked = area ?? (m ? (stat(m, pyLo, pyHi) ?? stat(m))?.area : undefined)
      setParams(picked == null ? { building: String(id) } : { building: String(id), area: String(picked) }, { replace: true })
    },
    [byId, pyLo, pyHi, setParams],
  )

  // 좌표가 완전히 같은 단지끼리만 한 마커로 합친다. 배율과 상관없어서 확대·축소해도 마커 구성이 바뀌지 않는다
  const bundles = useMemo(() => {
    const byPosition = new Map<string, Member[]>()
    markers.forEach((marker) => {
      const st = stat(marker, pyLo, pyHi)
      if (!st) return
      const key = `${marker.latitude},${marker.longitude}`
      const members = byPosition.get(key)
      if (members) members.push({ marker, stat: st })
      else byPosition.set(key, [{ marker, stat: st }])
    })
    // 큰 단지가 앞에 온다: 세대수, 세대수를 모르면 거래 건수로 견준다. 대표 단지와 겹칠 때 가격 마커로 남는 순서가 이것으로 정해진다
    const deals = (m: MapMarker) => m.areaPrices.reduce((sum, a) => sum + a.dealCount, 0)
    const byRank = (a: Member, b: Member) =>
      (b.marker.householdCount ?? 0) - (a.marker.householdCount ?? 0) || deals(b.marker) - deals(a.marker) || a.marker.id - b.marker.id
    byPosition.forEach((members) => members.sort(byRank))
    return [...byPosition.values()].sort((a, b) => byRank(a[0], b[0]))
  }, [markers, pyLo, pyHi])
  // 이 배율에서 마커마다 그릴 크기. 큰 마커와 겹치는 단지는 가격만 적힌 작은 마커로, 그래도 겹치면 점으로 그린다
  const sizes = useMemo(() => layoutMarkers(bundles, (members) => members[0].marker, level), [bundles, level])

  // 지도 만들기 (한 번)
  useEffect(() => {
    let canceled = false
    const container = mapEl.current!
    loadKakaoMaps()
      .then(() => {
        if (canceled) return
        const map = new kakao.maps.Map(container, {
          center: new kakao.maps.LatLng(START_CENTER.lat, START_CENTER.lng),
          level: START_LEVEL,
          minLevel: MIN_LEVEL,
        })
        map.addControl(new kakao.maps.ZoomControl(), kakao.maps.ControlPosition.BOTTOMRIGHT)
        kakao.maps.event.addListener(map, 'zoom_changed', () => setLevel(map.getLevel()))
        kakao.maps.event.addListener(map, 'click', () => setOpenBundle(null)) // 지도의 빈 곳을 누르면 목록을 닫는다
        // 움직임이나 확대·축소가 끝나면 그 화면의 범위로 다시 조회한다. 눈금에 맞춘 값이 같으면 다시 조회하지 않는다
        const syncBounds = () => {
          const next = boundsOfMap(map)
          setBounds((prev) =>
            prev && prev.swLat === next.swLat && prev.swLng === next.swLng && prev.neLat === next.neLat && prev.neLng === next.neLng ? prev : next,
          )
        }
        kakao.maps.event.addListener(map, 'idle', syncBounds)
        syncBounds()
        mapRef.current = map
        setMapState('ready')
      })
      .catch(() => {
        if (!canceled) setMapState('failed')
      })
    return () => {
      canceled = true
      overlaysRef.current = []
      shapesRef.current = []
      mapRef.current = null
      container.innerHTML = ''
    }
  }, [])

  // 지금 배율과 필터에 맞게 마커를 다시 그린다
  useEffect(() => {
    const map = mapRef.current
    if (mapState !== 'ready' || !map) return
    overlaysRef.current.forEach((o) => o.setMap(null))
    overlaysRef.current = []
    const shownStat = (m: MapMarker) => stat(m, pyLo, pyHi)

    /** 마커 조각을 지도에 올린다. 마우스를 올리면 다른 마커 위로 올라온다 */
    const put = (position: kakao.maps.LatLng, html: string, zIndex: number, onClick: () => void) => {
      const el = overlayElement(html, onClick)
      const overlay = new kakao.maps.CustomOverlay({ position, content: el, zIndex, clickable: true })
      el.addEventListener('mouseenter', () => overlay.setZIndex(3000))
      el.addEventListener('mouseleave', () => overlay.setZIndex(zIndex))
      overlay.setMap(map)
      overlaysRef.current.push(overlay)
      return el
    }

    // 넓은 배율: 단지 대신 지역 요약을 그린다. 화면 범위 안에 중심이 있는 지역만 올린다
    if (!showsBuildings) {
      if (!regions || !bounds) return
      regions.forEach((region) => {
        if (region.unit !== regionUnit) return
        if (region.latitude < Number(bounds.swLat) || region.latitude > Number(bounds.neLat)) return
        if (region.longitude < Number(bounds.swLng) || region.longitude > Number(bounds.neLng)) return
        // 최근 1년 전용 84㎡대 거래가 없는 지역은 가격 자리를 비워 흐리게 그린다
        const none = region.averageAmount == null
        const price = none ? '-' : wonShort(region.averageAmount!)
        const title = none ? ' title="최근 1년 전용 84㎡대 거래 없음"' : ''
        put(latLng(region), `<div class="dk ${none ? 'none' : ''}"${title}><span>${escapeHtml(region.name)}</span><b>${price}</b></div>`, none ? 900 : 1000, () => {
          map.setLevel(REGION_ZOOM_TO[region.unit])
          map.setCenter(latLng(region))
        })
      })
      return
    }

    // 단지 단위: 단지마다 마커 하나. 같은 좌표의 단지만 합쳐져 있다
    // 묶음 목록이 떠 있는 동안에는 그 묶음만 강조하고, 앞서 고른 단지의 강조는 잠시 끈다 (패널은 그대로 둔다)
    const placed: Placed[] = bundles.map((members) => ({
      selected: openBundle == null ? members.some((x) => x.marker.id === selectedId) : members[0].marker.id === openBundle,
      members,
      size: sizes.get(members),
    }))
    const dots: { marker: MapMarker; selected: boolean }[] = []
    markers.forEach((m) => {
      if (shownStat(m)) return
      const selected = selectedId === m.id && openBundle == null
      if (!m.areaPrices.length && (!filtering || selected)) dots.push({ marker: m, selected }) // 거래 없는 단지는 회색 점
      else if (selectedId === m.id) placed.push({ selected, out: true, members: [{ marker: m, stat: null }] })
    })

    const tip = (m: MapMarker, extra?: string) =>
      `<div class="mk-tip"><b>${escapeHtml(m.name)}</b><span>${escapeHtml(addressOf(m))}</span>${extra ? `<i>${extra}</i>` : ''}</div>`

    placed.forEach(({ selected, out, size, members }) => {
      const { marker: m, stat: st } = members[0]
      const zIndex = selected ? 2000 : 1000
      if (size && size !== 'full' && !selected && st) {
        const more = members.length > 1 ? ` 외 ${members.length - 1}개 단지` : ''
        const onClick = members.length === 1 ? () => select(m.id) : () => setOpenBundle(m.id)
        const extra = `${wonShort(st.price)} · ${pyOf(st.area)}평${more}`
        if (size === 'compact') put(latLng(m), `<div class="mk-s">${wonShort(st.price)}</div>${tip(m, extra)}`, 700, onClick).classList.add('compact')
        else put(latLng(m), `<div class="mk-dot price"></div>${tip(m, extra)}`, 500, onClick).classList.add('dot')
        return
      }
      if (members.length === 1) {
        const body = out || !st ? `<b>조건 밖</b>` : `<b>${wonShort(st.price)}</b><span>${pyOf(st.area)}평</span>`
        put(latLng(m), `<div class="mk ${selected ? 'sel' : ''}">${body}</div>${tip(m)}`, zIndex, () => select(m.id))
        return
      }
      // 같은 좌표의 단지들: 대표 단지를 단지 마커와 같은 모양으로 그리고 나머지 수를 덧붙인다. 누르면 목록이 뜬다
      const html = `<div class="mk ${selected ? 'sel' : ''}"><b>${st ? wonShort(st.price) : '-'}</b><span>${st ? `${pyOf(st.area)}평 ` : ''}+${members.length - 1}</span></div>`
      put(latLng(m), html, zIndex, () => setOpenBundle(openBundle === m.id ? null : m.id))
      if (openBundle !== m.id) return

      // 묶인 단지 목록
      const rows = members
        .map(({ marker, stat: s }, i) => {
          const households = marker.householdCount == null ? '' : ` · ${marker.householdCount.toLocaleString('ko-KR')}세대`
          return `<button data-i="${i}"><span><b>${escapeHtml(marker.name)}</b><small>${s ? `${pyOf(s.area)}평` : ''}${households}</small></span><em>${s ? wonShort(s.price) : ''}</em></button>`
        })
        .join('')
      const list = put(latLng(m), `<div class="bundle-pop"><div class="bl"><div class="bl-head">${members.length}개 단지</div>${rows}</div></div>`, 2500, () => {})
      list.querySelectorAll('button').forEach((button) => {
        button.addEventListener('click', () => select(members[Number(button.dataset.i)].marker.id))
      })
      // 목록 안에서 굴리거나 끌 때 지도가 따라 움직이지 않게 한다
      ;['wheel', 'mousedown', 'touchstart', 'dblclick'].forEach((type) => list.addEventListener(type, (e) => e.stopPropagation()))
    })
    dots.forEach(({ marker: m, selected }) => {
      put(latLng(m), `<div class="mk-dot ${selected ? 'sel' : ''}"></div>${tip(m, '거래 없음')}`, selected ? 2000 : 0, () => select(m.id)).classList.add('dot')
    })
  }, [mapState, level, showsBuildings, regionUnit, regions, bounds, markers, bundles, sizes, pyLo, pyHi, filtering, selectedId, openBundle, select])

  // 단지를 고르면 그 자리를 강조하고 지도를 옮긴다
  const selected = selectedId == null ? undefined : byId.get(selectedId)
  const boundaryQuery = useQuery({
    queryKey: ['building-boundary', selectedId],
    queryFn: () => fetchBuildingBoundary(selectedId!),
    enabled: selectedId != null,
    staleTime: Infinity,
  })
  /** undefined = 아직 모름, null = 경계 없음(조회 실패 포함) */
  const selectedBoundary = boundaryQuery.isError ? null : boundaryQuery.data?.boundary
  useEffect(() => {
    const map = mapRef.current
    if (mapState !== 'ready' || !map) return
    if (selectedId == null) {
      clearShapes()
      centeredIdRef.current = null
      return
    }
    // 고른 단지가 받아 둔 목록에 없으면(다른 곳을 보고 있으면) 옮기지 않는다. 같은 단지로는 한 번만 옮긴다
    if (!selected || centeredIdRef.current === selectedId) return
    centeredIdRef.current = selectedId
    clearShapes()
    // 동별 보기였다면 단지가 보이는 배율로 확대하고, 왼쪽 패널에 가려지지 않게 민다
    if (map.getLevel() > SELECT_LEVEL) map.setLevel(SELECT_LEVEL)
    const position = latLng(selected)
    map.setCenter(position)
    const projection = map.getProjection()
    const point = projection.containerPointFromCoords(position)
    map.setCenter(projection.coordsFromContainerPoint(new kakao.maps.Point(point.x - PANEL_SHIFT, point.y)))
  }, [mapState, selectedId, selected, clearShapes])

  // 고른 단지의 경계선. 경계가 없는 단지는 세대수에 비례한 크기의 원으로 대신한다
  useEffect(() => {
    if (mapState !== 'ready' || !selected || selectedBoundary === undefined) return
    if (selectedBoundary) showShapes(toPolygons(selectedBoundary))
    else {
      const radius = 70 + (Math.min(selected.householdCount ?? 0, 3000) / 3000) * 110
      showShapes([new kakao.maps.Circle({ ...HIGHLIGHT, center: latLng(selected), radius })])
    }
  }, [mapState, selected, selectedBoundary, showShapes])

  // 필터 창은 바깥을 누르면 닫는다
  useEffect(() => {
    if (!openFilter) return
    const close = () => setOpenFilter(null)
    document.addEventListener('click', close)
    return () => document.removeEventListener('click', close)
  }, [openFilter])

  const hits = useMemo(() => {
    const w = word.trim()
    return w ? markers.filter((m) => m.name.includes(w) || m.legalDongName.includes(w)).slice(0, 8) : []
  }, [word, markers])

  const pyLabel = !filtering ? '평수' : pyLo === 0 ? `${pyHi}평 이하` : pyHi >= PY_MAX ? `${pyLo}평 이상` : `${pyLo}~${pyHi}평`
  const toggle = (key: FilterKey) => (e: React.MouseEvent) => {
    e.stopPropagation()
    setOpenFilter(openFilter === key ? null : key)
  }
  const listFilter = (key: FilterKey, items: { label: string; todo?: boolean }[]) => (
    <div className="filter">
      <button className="chip" onClick={toggle(key)}>
        {items[0].label}
        <i>▾</i>
      </button>
      {openFilter === key && (
        <div className="pop card" onClick={(e) => e.stopPropagation()}>
          {items.map((item, i) => (
            <button key={item.label} disabled={item.todo} className={i === 0 ? 'on' : ''}>
              {item.label}
              {i === 0 ? <span>✓</span> : <small>준비 중</small>}
            </button>
          ))}
        </div>
      )}
    </div>
  )

  return (
    <div className={`map-screen${selectedId != null ? ' open' : ''}`}>
      <div className="mp-map" ref={mapEl} />
      <div className="top">
        <div className="card search">
          <input
            type="search"
            placeholder="단지 이름이나 동 이름 검색"
            autoComplete="off"
            value={word}
            onChange={(e) => {
              setWord(e.target.value)
              setShowResults(true)
            }}
          />
          {showResults && hits.length > 0 && (
            <div className="results">
              {hits.map((m) => (
                <button
                  key={m.id}
                  onClick={() => {
                    setShowResults(false)
                    setWord(m.name)
                    select(m.id)
                  }}
                >
                  <span>{m.name}</span>
                  <small>{m.legalDongName}</small>
                </button>
              ))}
            </div>
          )}
        </div>
        <div className="filters">
          {listFilter('housing', HOUSING)}
          {listFilter('deal', DEALS)}
          <div className="filter">
            <button className={`chip${filtering ? ' on' : ''}`} onClick={toggle('py')}>
              <span>{pyLabel}</span>
              <i>▾</i>
            </button>
            {openFilter === 'py' && (
              <div className="pop card slider-pop" onClick={(e) => e.stopPropagation()}>
                <div className="sl-head">
                  <b>{filtering ? pyLabel : '전체 평수'}</b>
                  <small>공급 평형 기준 (전용면적으로 추정)</small>
                </div>
                <div className="range">
                  <div className="track">
                    <div className="fill" style={{ left: `${(pyLo / PY_MAX) * 100}%`, right: `${100 - (pyHi / PY_MAX) * 100}%` }} />
                  </div>
                  <input type="range" min={0} max={PY_MAX} step={5} value={pyLo} onChange={(e) => setPyLo(Math.min(Number(e.target.value), pyHi - 5))} />
                  <input type="range" min={0} max={PY_MAX} step={5} value={pyHi} onChange={(e) => setPyHi(Math.max(Number(e.target.value), pyLo + 5))} />
                </div>
                <div className="ticks">
                  {PY_TICKS.map((t) => (
                    <span key={t} style={{ left: `${(t / PY_MAX) * 100}%` }}>
                      {t}
                      {t === PY_MAX ? '+' : ''}
                    </span>
                  ))}
                </div>
                <button
                  className="sl-reset"
                  onClick={() => {
                    setPyLo(0)
                    setPyHi(PY_MAX)
                  }}
                >
                  전체 평수
                </button>
              </div>
            )}
          </div>
        </div>
      </div>
      {selectedId != null && (
        <BuildingPanel buildingId={selectedId} area={selectedArea} onAreaChange={(area) => select(selectedId, area)} onClose={() => select(null)} />
      )}
      {mapState === 'failed' ? (
        <div className="hint">지도를 불러오지 못했습니다</div>
      ) : (
        mapState === 'ready' &&
        (!showsBuildings ? (
          regionQuery.isError && <div className="hint">지역 요약을 불러오지 못했습니다</div>
        ) : isError ? (
          <div className="hint">단지 위치를 불러오지 못했습니다</div>
        ) : (
          isFetching && !markers.length && <div className="hint">단지 위치를 불러오는 중입니다</div>
        ))
      )}
    </div>
  )
}
