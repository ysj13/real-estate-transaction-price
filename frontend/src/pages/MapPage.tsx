import { useQuery } from '@tanstack/react-query'
import { useCallback, useEffect, useMemo, useRef, useState } from 'react'
import { useSearchParams } from 'react-router-dom'
import { fetchBuildingBoundary, fetchMapMarkers, fetchRegionBoundaries } from '../api/client'
import { BuildingPanel } from '../components/BuildingPanel'
import { loadKakaoMaps } from '../kakaoLoader'
import { buildBundleLevels, escapeHtml, hull, PY_MAX, pyOf, stat, wonShort } from '../mapUtil'
import type { MarkerStat } from '../mapUtil'
import type { Boundary, MapMarker } from '../types'
import './MapPage.css'

/** 처음 보여 줄 위치: 강남구 가운데쯤 */
const START_CENTER = { lat: 37.4975, lng: 127.06 }
const GU_NAME = '강남구'
// 카카오맵 배율(level)은 숫자가 작을수록 확대다 (1 이 가장 확대).
// 7 이상으로 축소하면 동별, 9 이상이면 구별 평균을 보여 준다. 임시 값이고 나중에 다시 정한다
const DONG_LEVEL = 7
const GU_LEVEL = 9
const START_LEVEL = 6
/** 가장 크게 확대한 배율. 묶음은 이 배율에서 시작해 축소하면서 합친다 */
const MIN_LEVEL = 1
/** 단지를 고르면 적어도 이 배율까지 확대한다 */
const SELECT_LEVEL = 5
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
  members: Member[]
}

const addressOf = (m: MapMarker) => `서울 ${GU_NAME} ${m.legalDongName} ${m.jibun ?? ''}`.trim()
const mean = (values: number[]) => values.reduce((a, v) => a + v, 0) / values.length
const HIGHLIGHT = { strokeColor: '#2563eb', strokeWeight: 3, strokeOpacity: 1, fillColor: '#2563eb', fillOpacity: 0.08 }
const latLng = (m: { latitude: number; longitude: number }) => new kakao.maps.LatLng(m.latitude, m.longitude)
/** GeoJSON 경계([경도, 위도])를 카카오맵 도형으로 바꾼다. 떨어진 땅마다 도형 하나씩 */
const toPolygons = (b: Boundary) =>
  b.coordinates.map(
    (rings) =>
      new kakao.maps.Polygon({ ...HIGHLIGHT, path: rings.map((ring) => ring.map(([lng, lat]) => new kakao.maps.LatLng(lat, lng))) }),
  )
const boundsOf = (points: kakao.maps.LatLng[]) => {
  const bounds = new kakao.maps.LatLngBounds()
  points.forEach((p) => bounds.extend(p))
  return bounds
}

/** 좌표 한 점에 붙는 마커 조각을 만든다. 크기가 없는 틀 안에 내용을 넣어 내용이 스스로 자리를 잡게 한다 */
function overlayElement(html: string, onClick: () => void): HTMLElement {
  const el = document.createElement('div')
  el.className = 'ov'
  el.innerHTML = html
  el.addEventListener('click', onClick)
  return el
}

export function MapPage() {
  const { data, isPending, isError } = useQuery({ queryKey: ['map-markers'], queryFn: fetchMapMarkers })
  const markers = useMemo(() => data ?? [], [data])
  const byId = useMemo(() => new Map(markers.map((m) => [m.id, m])), [markers])
  // 구·동 경계. 못 받아도 지도는 그대로 쓰고, 강조선만 임시 도형으로 대신한다
  const regions = useQuery({ queryKey: ['region-boundaries'], queryFn: fetchRegionBoundaries, staleTime: Infinity }).data
  const regionByName = useMemo(() => new Map((regions ?? []).map((r) => [r.name, r.boundary])), [regions])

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
  /** 지금 배율. 배율이 바뀌면 다시 그린다 */
  const [level, setLevel] = useState(START_LEVEL)
  /** 목록이 떠 있는 묶음의 대표 단지 id */
  const [openBundle, setOpenBundle] = useState<number | null>(null)

  const mapEl = useRef<HTMLDivElement>(null)
  const mapRef = useRef<kakao.maps.Map | null>(null)
  /** 지금 지도에 올라가 있는 마커들 / 강조선들 */
  const overlaysRef = useRef<kakao.maps.Overlay[]>([])
  const shapesRef = useRef<kakao.maps.Overlay[]>([])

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

  // 배율별 묶음. 단지 목록과 평수 필터가 바뀔 때만 다시 계산하고, 지도를 움직이거나 단지를 골라도 그대로다
  const bundleLevels = useMemo(
    () =>
      buildBundleLevels(
        markers.flatMap((marker) => {
          const st = stat(marker, pyLo, pyHi)
          return st ? [{ marker, stat: st }] : []
        }),
        MIN_LEVEL,
        DONG_LEVEL - 1,
      ),
    [markers, pyLo, pyHi],
  )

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
        kakao.maps.event.addListener(map, 'zoom_start', () => setOpenBundle(null)) // 배율이 바뀌면 묶음 구성이 달라지므로 목록을 닫는다
        kakao.maps.event.addListener(map, 'zoom_changed', () => setLevel(map.getLevel()))
        kakao.maps.event.addListener(map, 'click', () => setOpenBundle(null)) // 지도의 빈 곳을 누르면 목록을 닫는다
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
    if (!markers.length) return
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

    // 구·동 묶음 마커: 평균은 평수 필터가 없으면 전용 84㎡ 안팎(31~37평), 있으면 그 범위의 대표 면적 기준
    const groupMarker = (name: string, list: MapMarker[], closest: number, farthest: number) => {
      if (!list.some(shownStat)) return
      const prices = list.flatMap((m) => {
        const st = filtering ? shownStat(m) : stat(m, 31, 37)
        return st ? [st.price] : []
      })
      const center = new kakao.maps.LatLng(mean(list.map((m) => m.latitude)), mean(list.map((m) => m.longitude)))
      const html = `<div class="dk"><span>${escapeHtml(name)}</span><b>${prices.length ? wonShort(mean(prices)) : '-'}</b></div>`
      put(center, html, 1000, () => {
        // 구역 강조선을 그리고, 그 구역이 화면에 들어오도록 확대한다 (적어도 다음 단계가 보이는 배율까지).
        const boundary = regionByName.get(name)
        let points: kakao.maps.LatLng[]
        if (boundary) {
          showShapes(toPolygons(boundary))
          points = boundary.coordinates.flatMap((rings) => rings[0].map(([lng, lat]) => new kakao.maps.LatLng(lat, lng)))
        } else {
          // 경계를 못 받았으면 그 안의 단지들을 여유 있게 감싼 선으로 대신한다
          const pad = 0.0035
          const around: [number, number][] = []
          list.forEach((m) => {
            for (let a = 0; a < 12; a++) {
              around.push([m.longitude + Math.cos((a * Math.PI) / 6) * pad * 1.26, m.latitude + Math.sin((a * Math.PI) / 6) * pad])
            }
          })
          points = hull(around).map(([lng, lat]) => new kakao.maps.LatLng(lat, lng))
          showShapes([new kakao.maps.Polygon({ ...HIGHLIGHT, path: points })])
        }
        // 패널이 열려 있으면 패널에 가려지는 왼쪽만큼 비워 둔다
        map.setBounds(boundsOf(points), 32, 32, 32, selectedId != null ? PANEL_SHIFT * 2 + 32 : 32)
        const fitted = Math.min(Math.max(map.getLevel(), closest), farthest)
        if (fitted !== map.getLevel()) map.setLevel(fitted)
      })
    }

    if (level >= GU_LEVEL) {
      groupMarker(GU_NAME, markers, DONG_LEVEL, GU_LEVEL - 1)
      return
    }
    if (level >= DONG_LEVEL) {
      const byDong = new Map<string, MapMarker[]>()
      markers.forEach((m) => byDong.set(m.legalDongName, [...(byDong.get(m.legalDongName) ?? []), m]))
      byDong.forEach((list, dong) => groupMarker(dong, list, 3, DONG_LEVEL - 1))
      return
    }

    // 단지 단위: 배율별로 미리 만들어 둔 묶음을 그대로 그린다. 선택한 단지가 있어도 묶음은 바뀌지 않는다
    const bundles = bundleLevels.get(Math.max(level, MIN_LEVEL)) ?? []
    // 묶음 목록이 떠 있는 동안에는 그 묶음만 강조하고, 앞서 고른 단지의 강조는 잠시 끈다 (패널은 그대로 둔다)
    const placed: Placed[] = bundles.map(({ members }) => ({
      selected: openBundle == null ? members.some((x) => x.marker.id === selectedId) : members[0].marker.id === openBundle,
      members,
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

    placed.forEach(({ selected, out, members }) => {
      const { marker: m, stat: st } = members[0]
      const zIndex = selected ? 2000 : 1000
      if (members.length === 1) {
        const body = out || !st ? `<b>조건 밖</b>` : `<b>${wonShort(st.price)}</b><span>${pyOf(st.area)}평</span>`
        put(latLng(m), `<div class="mk ${selected ? 'sel' : ''}">${body}</div>${tip(m)}`, zIndex, () => select(m.id))
        return
      }
      // 묶음 마커: 대표 단지(세대수가 가장 큰 단지)의 가격 + 단지 수. 누르면 묶인 단지 목록이 뜬다
      const html = `<div class="mk bundle ${selected ? 'sel' : ''}"><b>${st ? wonShort(st.price) : '-'}</b><span>${members.length}개 단지</span></div>`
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
  }, [mapState, level, markers, bundleLevels, pyLo, pyHi, filtering, selectedId, openBundle, select, regionByName, showShapes])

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
    if (mapState !== 'ready' || !map || !markers.length) return
    clearShapes()
    if (!selected) return
    // 동별 보기였다면 단지가 보이는 배율로 확대하고, 왼쪽 패널에 가려지지 않게 민다
    if (map.getLevel() > SELECT_LEVEL) map.setLevel(SELECT_LEVEL)
    const position = latLng(selected)
    map.setCenter(position)
    const projection = map.getProjection()
    const point = projection.containerPointFromCoords(position)
    map.setCenter(projection.coordsFromContainerPoint(new kakao.maps.Point(point.x - PANEL_SHIFT, point.y)))
  }, [mapState, selectedId, selected, markers.length, clearShapes])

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
        (isPending || isError) && <div className="hint">{isPending ? '단지 위치를 불러오는 중입니다' : '단지 위치를 불러오지 못했습니다'}</div>
      )}
    </div>
  )
}
