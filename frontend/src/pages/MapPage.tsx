import { useQuery } from '@tanstack/react-query'
import L from 'leaflet'
import 'leaflet/dist/leaflet.css'
import { useCallback, useEffect, useMemo, useRef, useState } from 'react'
import { useSearchParams } from 'react-router-dom'
import { fetchBuildingBoundary, fetchMapMarkers, fetchRegionBoundaries } from '../api/client'
import { BuildingPanel } from '../components/BuildingPanel'
import { buildBundleLevels, escapeHtml, hull, PY_MAX, pyOf, stat, wonShort } from '../mapUtil'
import type { MarkerStat } from '../mapUtil'
import type { Boundary, MapMarker } from '../types'
import './MapPage.css'

/** 처음 보여 줄 위치: 강남구 가운데쯤 */
const START_CENTER: [number, number] = [37.4975, 127.06]
const GU_NAME = '강남구'
// 13 이하로 축소하면 동별, 11 이하면 구별 평균을 보여 준다. 임시 값이고 나중에 다시 정한다
const DONG_ZOOM = 13
const GU_ZOOM = 11
/** 지도를 가장 크게 확대한 배율. 묶음은 이 배율에서 시작해 축소하면서 합친다 */
const MAX_ZOOM = 18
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

const divIcon = (html: string) => L.divIcon({ className: '', iconAnchor: [0, 0], html })
const addressOf = (m: MapMarker) => `서울 ${GU_NAME} ${m.umdNm} ${m.jibun ?? ''}`.trim()
const mean = (values: number[]) => values.reduce((a, v) => a + v, 0) / values.length
const HIGHLIGHT = { color: '#2563eb', weight: 3, fillColor: '#2563eb', fillOpacity: 0.08, interactive: false }
/** GeoJSON 경계([경도, 위도])를 Leaflet 도형으로 바꾼다 */
const toPolygon = (b: Boundary) =>
  L.polygon(
    b.coordinates.map((poly) => poly.map((ring) => ring.map(([lng, lat]) => [lat, lng] as [number, number]))),
    HIGHLIGHT,
  )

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

  const mapEl = useRef<HTMLDivElement>(null)
  const mapRef = useRef<L.Map | null>(null)
  const layerRef = useRef<L.LayerGroup | null>(null)
  const areaLayerRef = useRef<L.LayerGroup | null>(null)

  /** 단지를 연다. 면적은 지정값 → 지금 평수 범위의 대표 면적 → 전체 대표 면적 순으로 고른다. null 이면 닫는다 */
  const select = useCallback(
    (id: number | null, area?: number) => {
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

  const drawRef = useRef<() => void>(() => {})
  /** 목록이 떠 있는 묶음의 대표 단지 id */
  const openBundleRef = useRef<number | null>(null)

  // 배율별 묶음. 단지 목록과 평수 필터가 바뀔 때만 다시 계산하고, 지도를 움직이거나 단지를 골라도 그대로다
  const bundleLevels = useMemo(
    () =>
      buildBundleLevels(
        markers.flatMap((marker) => {
          const st = stat(marker, pyLo, pyHi)
          return st ? [{ marker, stat: st }] : []
        }),
        DONG_ZOOM + 1,
        MAX_ZOOM,
      ),
    [markers, pyLo, pyHi],
  )

  /**
   * 클릭 처리가 끝난 뒤에 다시 그린다. 다른 마커를 누르면 Leaflet 이 열려 있던 목록을 먼저 닫는데,
   * 그때 바로 다시 그리면 방금 눌린 마커가 지워져서 클릭이 전달되지 않는다.
   */
  const redrawSoon = useCallback(() => setTimeout(() => drawRef.current()), [])

  /** 지금 배율과 필터에 맞게 마커를 다시 그린다 */
  const draw = useCallback(() => {
    const map = mapRef.current
    const layer = layerRef.current
    const areaLayer = areaLayerRef.current
    if (!map || !layer || !areaLayer) return
    layer.clearLayers()
    if (!markers.length) return
    const zoom = map.getZoom()
    const shownStat = (m: MapMarker) => stat(m, pyLo, pyHi)

    // 구·동 묶음 마커: 평균은 평수 필터가 없으면 전용 84㎡ 안팎(31~37평), 있으면 그 범위의 대표 면적 기준
    const groupMarker = (name: string, list: MapMarker[], minZoom: number, maxZoom: number) => {
      if (!list.some(shownStat)) return
      const prices = list.flatMap((m) => {
        const st = filtering ? shownStat(m) : stat(m, 31, 37)
        return st ? [st.price] : []
      })
      const center: [number, number] = [mean(list.map((m) => m.latitude)), mean(list.map((m) => m.longitude))]
      const html = `<div class="dk"><span>${escapeHtml(name)}</span><b>${prices.length ? wonShort(mean(prices)) : '-'}</b></div>`
      L.marker(center, { icon: divIcon(html) })
        .addTo(layer)
        .on('click', () => {
          // 구역 강조선을 그리고, 그 구역이 화면에 들어오도록 확대한다 (적어도 다음 단계가 보이는 배율까지).
          areaLayer.clearLayers()
          const boundary = regionByName.get(name)
          let polygon: L.Polygon
          if (boundary) polygon = toPolygon(boundary)
          else {
            // 경계를 못 받았으면 그 안의 단지들을 여유 있게 감싼 선으로 대신한다
            const pad = 0.0035
            const around: [number, number][] = []
            list.forEach((m) => {
              for (let a = 0; a < 12; a++) {
                around.push([m.longitude + Math.cos((a * Math.PI) / 6) * pad * 1.26, m.latitude + Math.sin((a * Math.PI) / 6) * pad])
              }
            })
            polygon = L.polygon(hull(around).map(([lng, lat]) => [lat, lng] as [number, number]), HIGHLIGHT)
          }
          polygon.addTo(areaLayer)
          const bounds = polygon.getBounds()
          map.setView(bounds.getCenter(), Math.min(Math.max(map.getBoundsZoom(bounds), minZoom), maxZoom))
        })
    }

    if (zoom <= GU_ZOOM) {
      groupMarker(GU_NAME, markers, GU_ZOOM + 1, DONG_ZOOM)
      return
    }
    if (zoom <= DONG_ZOOM) {
      const byDong = new Map<string, MapMarker[]>()
      markers.forEach((m) => byDong.set(m.umdNm, [...(byDong.get(m.umdNm) ?? []), m]))
      byDong.forEach((list, dong) => groupMarker(dong, list, DONG_ZOOM + 1, 17))
      return
    }

    // 단지 단위: 배율별로 미리 만들어 둔 묶음을 그대로 그린다. 선택한 단지가 있어도 묶음은 바뀌지 않는다
    const bundles = bundleLevels.get(Math.min(Math.max(Math.round(zoom), DONG_ZOOM + 1), MAX_ZOOM)) ?? []
    // 묶음 목록이 떠 있는 동안에는 그 묶음만 강조하고, 앞서 고른 단지의 강조는 잠시 끈다 (패널은 그대로 둔다)
    const openBundle = openBundleRef.current
    const placed: Placed[] = bundles.map(({ members }) => ({
      selected: openBundle == null ? members.some((x) => x.marker.id === selectedId) : members[0].marker.id === openBundle,
      members,
    }))
    const dots: { marker: MapMarker; selected: boolean }[] = []
    markers.forEach((m) => {
      if (shownStat(m)) return
      const selected = selectedId === m.id && openBundle == null
      if (!m.areas.length && (!filtering || selected)) dots.push({ marker: m, selected }) // 거래 없는 단지는 회색 점
      else if (selectedId === m.id) placed.push({ selected, out: true, members: [{ marker: m, stat: null }] })
    })

    const tip = (m: MapMarker, extra?: string) =>
      `<b>${escapeHtml(m.name)}</b><span>${escapeHtml(addressOf(m))}</span>${extra ? `<i>${extra}</i>` : ''}`

    placed.forEach(({ selected, out, members }) => {
      const { marker: m, stat: st } = members[0]
      const position: [number, number] = [m.latitude, m.longitude]
      if (members.length === 1) {
        const html = out || !st
          ? `<div class="mk ${selected ? 'sel' : ''}"><b>조건 밖</b></div>`
          : `<div class="mk ${selected ? 'sel' : ''}"><b>${wonShort(st.price)}</b><span>${pyOf(st.area)}평</span></div>`
        L.marker(position, { icon: divIcon(html), zIndexOffset: selected ? 2000 : 1000 })
          .addTo(layer)
          .bindTooltip(tip(m), { direction: 'top', offset: [0, -60], className: 'mk-tip' })
          .on('click', () => select(m.id))
        return
      }
      // 묶음 마커: 대표 단지(세대수가 가장 큰 단지)의 가격 + 단지 수. 누르면 묶인 단지 목록이 뜬다
      const html = `<div class="mk bundle ${selected ? 'sel' : ''}"><b>${st ? wonShort(st.price) : '-'}</b><span>${members.length}개 단지</span></div>`
      L.marker(position, { icon: divIcon(html), zIndexOffset: selected ? 2000 : 1000 })
        .addTo(layer)
        .on('click', () => {
          openBundleRef.current = m.id
          const box = document.createElement('div')
          box.className = 'bl'
          box.innerHTML =
            `<div class="bl-head">${members.length}개 단지</div>` +
            members
              .map(({ marker, stat: s }, i) => {
                const households = marker.householdCount == null ? '' : ` · ${marker.householdCount.toLocaleString('ko-KR')}세대`
                return `<button data-i="${i}"><span><b>${escapeHtml(marker.name)}</b><small>${s ? `${pyOf(s.area)}평` : ''}${households}</small></span><em>${s ? wonShort(s.price) : ''}</em></button>`
              })
              .join('')
          box.querySelectorAll('button').forEach((el) => {
            el.onclick = () => {
              map.closePopup()
              select(members[Number(el.dataset.i)].marker.id)
            }
          })
          L.popup({ className: 'bundle-pop', offset: [0, -58], closeButton: false, minWidth: 250, maxWidth: 250 })
            .setLatLng(position)
            .setContent(box)
            // 목록을 닫으면 원래 선택 표시로 되돌린다
            .on('remove', () => {
              if (openBundleRef.current !== m.id) return
              openBundleRef.current = null
              redrawSoon()
            })
            .openOn(map)
          redrawSoon()
        })
    })
    dots.forEach(({ marker: m, selected }) => {
      L.marker([m.latitude, m.longitude], { icon: divIcon(`<div class="mk-dot ${selected ? 'sel' : ''}"></div>`), zIndexOffset: selected ? 2000 : 0 })
        .addTo(layer)
        .bindTooltip(tip(m, '거래 없음'), { direction: 'top', offset: [0, -10], className: 'mk-tip' })
        .on('click', () => select(m.id))
    })
  }, [markers, bundleLevels, pyLo, pyHi, filtering, selectedId, select, regionByName, redrawSoon])

  // Leaflet 이벤트는 처음 한 번만 걸고, 항상 최신 draw 를 부르게 한다
  useEffect(() => {
    drawRef.current = draw
  }, [draw])

  // 지도 만들기 (한 번)
  useEffect(() => {
    const map = L.map(mapEl.current!, { zoomControl: false, maxZoom: MAX_ZOOM }).setView(START_CENTER, 14)
    L.control.zoom({ position: 'bottomright' }).addTo(map)
    map.attributionControl.setPrefix(false)
    L.tileLayer('https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png', { attribution: '&copy; OpenStreetMap contributors' }).addTo(map)
    mapRef.current = map
    layerRef.current = L.layerGroup().addTo(map)
    areaLayerRef.current = L.layerGroup().addTo(map)
    map.on('zoomstart', () => map.closePopup()) // 배율이 바뀌면 묶음 구성이 달라지므로 목록을 닫는다
    map.on('zoomend', () => drawRef.current())
    return () => {
      map.remove()
      mapRef.current = null
    }
  }, [])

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
    const areaLayer = areaLayerRef.current
    if (!map || !areaLayer || !markers.length) return
    if (selectedId == null) {
      areaLayer.clearLayers()
      return
    }
    if (!selected) return
    areaLayer.clearLayers()
    // 왼쪽 패널에 가려지지 않게 민다. 동별 보기였다면 단지가 보이는 배율로 확대한다
    const zoom = Math.max(map.getZoom(), DONG_ZOOM + 2)
    const p = map.project([selected.latitude, selected.longitude], zoom)
    map.setView(map.unproject([p.x - PANEL_SHIFT, p.y], zoom), zoom)
  }, [selectedId, selected, markers.length])

  // 고른 단지의 경계선. 경계가 없는 단지는 세대수에 비례한 크기의 원으로 대신한다
  useEffect(() => {
    const areaLayer = areaLayerRef.current
    if (!areaLayer || !selected || selectedBoundary === undefined) return
    areaLayer.clearLayers()
    if (selectedBoundary) toPolygon(selectedBoundary).addTo(areaLayer)
    else {
      const radius = 70 + (Math.min(selected.householdCount ?? 0, 3000) / 3000) * 110
      L.circle([selected.latitude, selected.longitude], { ...HIGHLIGHT, radius }).addTo(areaLayer)
    }
  }, [selected, selectedBoundary])

  useEffect(() => {
    draw()
  }, [draw])

  // 필터 창은 바깥을 누르면 닫는다
  useEffect(() => {
    if (!openFilter) return
    const close = () => setOpenFilter(null)
    document.addEventListener('click', close)
    return () => document.removeEventListener('click', close)
  }, [openFilter])

  const hits = useMemo(() => {
    const w = word.trim()
    return w ? markers.filter((m) => m.name.includes(w) || m.umdNm.includes(w)).slice(0, 8) : []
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
                  <small>{m.umdNm}</small>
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
      {(isPending || isError) && (
        <div className="hint">{isPending ? '단지 위치를 불러오는 중입니다' : '단지 위치를 불러오지 못했습니다'}</div>
      )}
    </div>
  )
}
