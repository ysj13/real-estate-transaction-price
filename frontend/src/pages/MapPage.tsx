import { useQuery } from '@tanstack/react-query'
import { useCallback, useEffect, useMemo, useRef, useState } from 'react'
import { useLocation, useNavigate, useParams, useSearchParams } from 'react-router-dom'
import { fetchBuildingBoundary, fetchMapMarkers, fetchRegionSummaries, fetchBuilding } from '../api/client'
import type { MapBounds } from '../api/client'
import { BottomSheet } from '../components/BottomSheet'
import { BuildingPanel } from '../components/BuildingPanel'
import { MapControls } from '../components/MapControls'
import { MapFilters } from '../components/MapFilters'
import { SearchBox } from '../components/SearchBox'
import { keepCards, StreetCard } from '../components/StreetCard'
import type { CardBuildings, StreetCardTarget } from '../components/StreetCard'
import { buildingLabel, wonShort } from '../format'
import { loadNaverMaps, naverStyleId } from '../naverLoader'
import { bundleByDistance, DEFAULT_HOUSING, escapeHtml, isPyFiltered, PY_MAX, pyOf, stat } from '../mapUtil'
import type { MarkerStat } from '../mapUtil'
import type { Boundary, DealKind, HousingType, MapMarker, RegionUnit, SearchResult } from '../types'
import { serviceAreaBounds } from '../serviceArea'
import { useIsMobile } from '../useIsMobile'
import './MapPage.css'

/** 처음 보여 줄 위치: 강남구 가운데쯤 */
const START_CENTER = { lat: 37.4975, lng: 127.06 }
// 네이버 지도 배율(zoom)은 숫자가 클수록 확대다. GL 방식 지도 기준이다 (같은 숫자에서 일반 방식보다 두 배 크게 그린다).
// GL 방식은 배율이 소수로도 멈추므로(휠 한 칸에 0.15 쯤) 경계를 정수 사이에 둔다.
// 13.5 이상은 단지(바탕 지도에 아파트 이름이 보이기 시작하는 배율), 11.5 이상은 법정동, 8.5 이상은 시군구, 그보다 넓으면 시도 요약을 그린다. 한 화면에는 한 종류만 그린다
const BUILDING_ZOOM = 13.5
const DONG_ZOOM = 11.5
const SIGUNGU_ZOOM = 8.5
/** 지역 마커를 누르면 한 단계 아래가 보이는 이 배율까지 확대한다 */
const REGION_ZOOM_TO: Record<RegionUnit, number> = { SIDO: 10, SIGUNGU: 13, DONG: 16 }
/** 조회 범위를 이 간격(도)의 눈금에 맞춰 바깥으로 넓힌다. 조금 움직여서는 다시 조회하지 않게 된다 */
const BOUNDS_GRID = 0.02
/** 마커에 마우스를 이만큼(ms) 올려 두면 거리뷰 카드를 띄운다 */
const HOVER_DELAY = 250
/** 묶음 기준 거리는 마커 폭의 이 비율이다. 중심 단지에서 그 거리 안의 단지를 한 마커로 묶는다 */
const BUNDLE_RATIO = 0.85
/** 마커 폭을 재지 못했을 때 쓰는 값(px) */
const DEFAULT_MARKER_WIDTH = 70
/** 화면에 그려지는 단지 마커의 폭(px)을 잰다. 마커 모양(CSS)을 바꾸면 묶음 기준 거리가 따라 바뀐다 */
function measureMarkerWidth(container: HTMLElement): number {
  const sample = document.createElement('div')
  sample.className = 'mk'
  sample.style.visibility = 'hidden'
  sample.innerHTML = '<span>88개 단지</span><b>88.8억</b>'
  container.appendChild(sample)
  const width = sample.offsetWidth
  sample.remove()
  return width || DEFAULT_MARKER_WIDTH
}
const START_ZOOM = 16
/** 가장 크게 확대한 배율 */
const MAX_ZOOM = 18
/** 단지를 고르면 적어도 이 배율까지 확대한다 */
const SELECT_ZOOM = 16
/** 지도가 이 시간(ms) 동안 움직이지 않으면 멈춘 것으로 본다 */
const SETTLE_MS = 150
/** 왼쪽 패널이 가리는 너비의 절반. 단지를 열 때 남은 지도 영역 가운데로 밀어 준다. 폰 폭에서는 단지 화면이 지도를 다 덮으므로 밀지 않는다 */
const PANEL_SHIFT = 200
/** 폰 폭에서 묶음 목록 시트가 올라오면 그 묶음의 마커를 시트 위에 남은 지도의 이 높이(비율)쯤으로 올린다 */
const SHEET_MARKER_AT = 0.6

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

/** 지금 화면을 눈금에 맞춰 넓힌 조회 범위 */
function boundsOfMap(map: naver.maps.Map): MapBounds {
  const bounds = map.getBounds()
  const sw = bounds.getSW()
  const ne = bounds.getNE()
  const down = (v: number) => (Math.floor(v / BOUNDS_GRID) * BOUNDS_GRID).toFixed(2)
  const up = (v: number) => (Math.ceil(v / BOUNDS_GRID) * BOUNDS_GRID).toFixed(2)
  return { swLat: down(sw.lat()), swLng: down(sw.lng()), neLat: up(ne.lat()), neLng: up(ne.lng()) }
}
/** 고른 단지의 경계선과 안쪽 채움. 대표색(MapPage.css 의 --accent)이다. 지도 위에서 대표색을 쓰는 곳은 고른 단지 하나뿐이다 */
const HIGHLIGHT = { strokeColor: '#f3a340', strokeWeight: 2, strokeOpacity: 1, fillColor: '#f3a340', fillOpacity: 0.18 }
const latLng = (m: { latitude: number; longitude: number }) => new naver.maps.LatLng(m.latitude, m.longitude)
/** 지역을 고르면 한 단계 아래가 보이는 배율로 확대해 그 지역으로 옮긴다 */
function zoomToRegion(map: naver.maps.Map, region: { unit: RegionUnit; latitude: number; longitude: number }) {
  map.setZoom(REGION_ZOOM_TO[region.unit])
  map.setCenter(latLng(region))
}
/** GeoJSON 경계([경도, 위도])를 지도 도형으로 바꾼다. 떨어진 땅마다 도형 하나씩 */
const toPolygons = (b: Boundary) => b.coordinates.map((rings) => new naver.maps.Polygon({ ...HIGHLIGHT, paths: rings.map((ring) => ring.map(([lng, lat]) => new naver.maps.LatLng(lat, lng))) }))

/** 마커 조각이 서서히 사라지는 데 걸리는 시간 (ms). MapPage.css 의 .ov.out 과 같아야 한다 */
const FADE_MS = 300

/**
 * 지도에 올라 있는 마커 조각 하나.
 * 다시 그릴 때 같은 조각은 그대로 두므로, 그때마다 달라지는 순서(zIndex)와 누름 동작은 여기에 적어 두고 바꿔 끼운다
 */
interface Drawn {
  overlay: naver.maps.Marker
  el: HTMLElement
  zIndex: number
  onClick: (e: MouseEvent) => void
}

/** 좌표 한 점에 붙는 마커 조각을 만든다. 크기가 없는 틀 안에 내용을 넣어 내용이 스스로 자리를 잡게 한다. 새로 만든 조각은 서서히 나타난다 */
function overlayElement(html: string): HTMLElement {
  const el = document.createElement('div')
  el.className = 'ov in'
  el.innerHTML = html
  return el
}

export function MapPage() {
  /** 지도와 검색이 조회하는 주거 형태들. 필터에서 여러 개를 고른다 */
  const [housingTypes, setHousingTypes] = useState<HousingType[]>(DEFAULT_HOUSING)
  /** 지도의 가격을 어느 거래로 낼지. 필터에서 매매와 전세 중 하나를 고른다. 단지 화면도 이 거래 유형으로 열린다 */
  const [dealKind, setDealKind] = useState<DealKind>('SALE')
  /** 폰 폭인가. 묶음 목록을 시트로 띄우고, 거리뷰 카드는 띄우지 않는다 */
  const mobile = useIsMobile()
  /** 지금 배율. 배율이 바뀌면 다시 그린다 */
  const [zoom, setZoom] = useState(START_ZOOM)
  const [markerWidth, setMarkerWidth] = useState(DEFAULT_MARKER_WIDTH)
  /** 조회 범위. 지도가 멈출 때마다 바뀐다. 지도를 만들기 전에는 null */
  const [bounds, setBounds] = useState<MapBounds | null>(null)
  /** 단지를 그리는 배율인가. 아니면 조회하지 않는다 */
  const showsBuildings = zoom >= BUILDING_ZOOM
  // 화면 범위의 단지. 그 거래 유형의 거래가 있는 단지만 받는다. 이유: 거래 없는 단지가 절반을 넘어 지도를 덮고 조회가 느려진다.
  // 범위만 바뀌어 다시 받는 동안에는 앞서 받은 것을 그대로 보여 준다.
  // 주거 형태나 거래 유형이 바뀌면 앞의 것은 다른 조건의 값이라 보여 주지 않는다
  const { data, isFetching, isError, isPlaceholderData } = useQuery({
    queryKey: ['map-markers', bounds, housingTypes, dealKind],
    queryFn: ({ signal }) => fetchMapMarkers(bounds!, housingTypes, dealKind, true, signal),
    enabled: bounds != null && showsBuildings,
    placeholderData: (previous, previousQuery) => (previousQuery?.queryKey[2] === housingTypes && previousQuery.queryKey[3] === dealKind ? previous : undefined),
    staleTime: 60_000,
  })
  // 넓은 배율에서 단지 대신 그리는 지역 요약. 단위마다 한 번만 받아 둔다
  const regionUnit: RegionUnit | null = showsBuildings ? null : zoom >= DONG_ZOOM ? 'DONG' : zoom >= SIGUNGU_ZOOM ? 'SIGUNGU' : 'SIDO'
  const regionQuery = useQuery({
    queryKey: ['region-summaries', regionUnit, housingTypes, dealKind],
    queryFn: () => fetchRegionSummaries(regionUnit!, housingTypes, dealKind),
    enabled: regionUnit != null,
    staleTime: Infinity,
  })
  const regions = regionQuery.data
  const navigate = useNavigate()
  const location = useLocation()
  /** 지도에서 단지를 열어 방문 기록에 한 칸 쌓았는가. 그러면 닫을 때 그 칸을 되돌린다 (폰의 뒤로 가기와 같은 길) */
  const opened = (location.state as { opened?: boolean } | null)?.opened === true
  const { buildingId } = useParams()
  const [params] = useSearchParams()
  // 주소에 숫자가 아닌 값이 들어오면 고르지 않은 것으로 본다
  const selectedId = /^\d+$/.test(buildingId ?? '') ? Number(buildingId) : null
  const selectedArea = Number(params.get('area')) > 0 ? Number(params.get('area')) : null
  // 고른 단지의 상세 정보. 화면 범위 밖의 단지를 찾아갈 좌표와, 거래가 없어 마커 목록에 없는 단지의 마커를 여기서 얻는다
  const detailQuery = useQuery({ queryKey: ['building', selectedId], queryFn: () => fetchBuilding(selectedId!), enabled: selectedId != null })
  const detail = detailQuery.data?.id === selectedId ? detailQuery.data : undefined
  // 지도에 그릴 단지. 고른 단지가 이 범위와 주거 형태에 드는데 받은 목록에 없으면 거래가 없는 단지이므로, 그 단지 하나만 거래 없는 마커로 더한다.
  // 이유: 검색으로 거래 없는 단지를 열었을 때 지도에 아무것도 없으면 어디인지 알 수 없다
  const markers = useMemo(() => {
    const list = data ?? []
    if (!detail || !data || isPlaceholderData || !bounds || detail.latitude == null || detail.longitude == null) return list
    const inside = detail.latitude >= Number(bounds.swLat) && detail.latitude <= Number(bounds.neLat) && detail.longitude >= Number(bounds.swLng) && detail.longitude <= Number(bounds.neLng)
    if (!inside || !housingTypes.includes(detail.housingType) || list.some((m) => m.id === detail.id)) return list
    const { id, name, legalDongName, jibun, householdCount, latitude, longitude } = detail
    return [...list, { id, name, legalDongName, jibun, householdCount, latitude, longitude, areaPrices: [] }]
  }, [data, isPlaceholderData, detail, bounds, housingTypes])
  const byId = useMemo(() => new Map(markers.map((m) => [m.id, m])), [markers])
  /** 고른 단지의 마커. 화면 범위 밖이거나 지도가 조회하지 않는 주거 형태의 건물이면 없다 */
  const selectedMarker = selectedId == null ? undefined : byId.get(selectedId)

  const [pyLo, setPyLo] = useState(0)
  const [pyHi, setPyHi] = useState(PY_MAX)
  const filtering = isPyFiltered(pyLo, pyHi)

  /** 지도 준비 상태. 네이버 지도 SDK 를 불러와 지도를 만든 뒤에 ready 가 된다 */
  const [mapState, setMapState] = useState<'loading' | 'ready' | 'failed'>('loading')
  /** 목록이 떠 있는 묶음의 대표 단지 id */
  const [openBundle, setOpenBundle] = useState<number | null>(null)

  /** 마우스를 올려 둔 건물과 그 조각(단지 마커 또는 묶음 목록의 줄). 거리뷰 카드를 띄운다 */
  const [hovered, setHovered] = useState<StreetCardTarget | null>(null)
  /** 고른 단지의 마커 조각 (묶여 있으면 그 묶음의 조각). 고른 단지의 카드는 마우스가 떠나도 남겨 둔다 */
  const [selectedEl, setSelectedEl] = useState<HTMLElement | null>(null)
  const hoverTimer = useRef(0)

  const mapEl = useRef<HTMLDivElement>(null)
  const mapRef = useRef<naver.maps.Map | null>(null)
  /** 지금 지도에 올라가 있는 마커 조각들 (열쇠는 자리와 내용) / 강조선들 */
  const overlaysRef = useRef(new Map<string, Drawn>())
  const shapesRef = useRef<naver.maps.Overlay[]>([])
  /** 지도를 이미 옮겨 준 단지 id. 범위를 다시 조회해도 같은 단지로 또 옮기지 않게 한다 */
  const centeredIdRef = useRef<number | null>(null)

  const clearShapes = useCallback(() => {
    shapesRef.current.forEach((s) => s.setMap(null))
    shapesRef.current = []
  }, [])
  const showShapes = useCallback(
    (shapes: naver.maps.Overlay[]) => {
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
        if (opened) navigate(-1)
        else navigate('/', { replace: true })
        return
      }
      const m = byId.get(id)
      const picked = area ?? (m ? (stat(m, pyLo, pyHi) ?? stat(m))?.area : undefined)
      // 단지가 열려 있지 않을 때만 방문 기록에 쌓는다. 그래야 뒤로 가기 한 번에 지도로 돌아온다
      const stacks = selectedId == null
      navigate(`/buildings/${id}${picked == null ? '' : `?area=${picked}`}`, { replace: !stacks, state: { opened: stacks || opened } })
    },
    [byId, pyLo, pyHi, navigate, selectedId, opened],
  )

  /** 단지 마커나 묶음 목록의 줄에 마우스를 잠깐 올려 두면 그 건물의 거리뷰 카드를 띄우고, 벗어나면 내린다 */
  const hover = (e: React.MouseEvent) => {
    const el = (e.target as HTMLElement).closest<HTMLElement>('[data-building]')
    const marker = el ? byId.get(Number(el.dataset.building)) : undefined
    window.clearTimeout(hoverTimer.current)
    if (!el || !marker) return setHovered(null)
    if (marker.id === hovered?.marker.id) return
    hoverTimer.current = window.setTimeout(() => setHovered({ marker, el }), HOVER_DELAY)
  }
  /** 마우스가 지도나 카드를 벗어나면 카드를 내린다. 지도와 카드 사이를 오갈 때는 두고, 지도로 돌아온 뒤는 hover 가 정한다 */
  const leave = (e: React.MouseEvent) => {
    window.clearTimeout(hoverTimer.current)
    const to = e.relatedTarget
    if (to instanceof Element && (to.closest('.sv-card') || mapEl.current?.contains(to))) return
    setHovered(null)
  }

  // 단지 사이의 실제 거리가 기준 안이면 한 마커로 묶는다. 기준 거리는 마커 폭이 그 배율에서 덮는 거리에서 나와서 확대하면 묶음이 풀린다
  const bundles = useMemo(() => {
    const members: Member[] = []
    markers.forEach((marker) => {
      const st = stat(marker, pyLo, pyHi)
      // 거래가 없는 단지도 묶음에 넣는다. 평수 조건을 걸었을 때는 조건에 맞는 단지만 남긴다
      if (st || (!marker.areaPrices.length && !filtering)) members.push({ marker, stat: st })
    })
    // 가격이 있는 단지가 먼저, 그 안에서는 큰 단지가 앞에 온다: 세대수, 세대수를 모르면 거래 건수로 견준다. 앞에 온 단지가 묶음의 중심이자 대표가 된다
    const deals = (m: MapMarker) => m.areaPrices.reduce((sum, a) => sum + a.dealCount, 0)
    members.sort(
      (a, b) => Number(b.stat != null) - Number(a.stat != null) || (b.marker.householdCount ?? 0) - (a.marker.householdCount ?? 0) || deals(b.marker) - deals(a.marker) || a.marker.id - b.marker.id,
    )
    // GL 방식 지도의 배율(zoom)에서 화면 1px 은 0.25 × 2^(18-zoom) m 다
    const meters = markerWidth * BUNDLE_RATIO * 0.25 * 2 ** (MAX_ZOOM - zoom)
    return bundleByDistance(members, (member) => member.marker, meters)
  }, [markers, pyLo, pyHi, filtering, zoom, markerWidth])

  // 지도 만들기 (한 번)
  useEffect(() => {
    let canceled = false
    const container = mapEl.current!
    let map: naver.maps.Map | null = null
    let settle = 0
    loadNaverMaps()
      .then(() => {
        if (canceled) return
        const created = new naver.maps.Map(container, {
          center: new naver.maps.LatLng(START_CENTER.lat, START_CENTER.lng),
          zoom: START_ZOOM,
          maxZoom: MAX_ZOOM,
          maxBounds: serviceAreaBounds(),
          gl: true,
          customStyleId: naverStyleId,
        })
        map = created
        // 지도의 빈 곳을 누르면 목록을 닫는다. 마우스로는 click, 손가락으로는 tap 으로 온다
        naver.maps.Event.addListener(created, 'click', () => setOpenBundle(null))
        naver.maps.Event.addListener(created, 'tap', () => setOpenBundle(null))
        // 움직임이나 확대·축소가 멈추면 그 화면의 배율과 범위를 읽는다. 움직이는 도중의 값은 따라가지 않는다.
        // (GL 방식 지도의 idle 은 타일을 다 받은 뒤에야 와서 몇 초씩 늦다. 그래서 범위가 바뀌는 신호가 잠잠해지기를 기다린다)
        // 눈금에 맞춘 범위가 같으면 다시 조회하지 않는다
        const sync = () => {
          setZoom(created.getZoom())
          const next = boundsOfMap(created)
          setBounds((prev) => (prev && prev.swLat === next.swLat && prev.swLng === next.swLng && prev.neLat === next.neLat && prev.neLng === next.neLng ? prev : next))
        }
        naver.maps.Event.addListener(created, 'bounds_changed', () => {
          window.clearTimeout(settle)
          settle = window.setTimeout(sync, SETTLE_MS)
        })
        sync()
        mapRef.current = created
        setMarkerWidth(measureMarkerWidth(container))
        setMapState('ready')
      })
      .catch(() => {
        if (!canceled) setMapState('failed')
      })
    return () => {
      canceled = true
      window.clearTimeout(settle)
      overlaysRef.current = new Map()
      shapesRef.current = []
      mapRef.current = null
      map?.destroy()
    }
    // 지도는 한 번만 만든다. 폰 폭 여부는 만들 때의 값을 쓴다
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [])

  // 지금 배율과 필터에 맞게 마커를 다시 그린다.
  // 달라진 조각만 넣고 뺀다: 같은 자리에 같은 내용인 조각은 그대로 두고, 새 조각은 서서히 나타나고, 없어진 조각은 서서히 사라진 뒤 지도에서 내린다
  useEffect(() => {
    const map = mapRef.current
    if (mapState !== 'ready' || !map) return
    const before = overlaysRef.current
    const next = new Map<string, Drawn>()

    /** 마커 조각을 지도에 올린다. 마우스를 올리면 다른 마커 위로 올라온다. 새로 만들었으면 그 조각을, 이미 있던 조각이면 null 을 돌려준다 */
    const put = (position: naver.maps.LatLng, html: string, zIndex: number, onClick: (e: MouseEvent) => void) => {
      const key = `${position.lat()},${position.lng()}|${html}`
      const kept = before.get(key)
      if (kept) {
        kept.onClick = onClick
        if (kept.zIndex !== zIndex) kept.overlay.setZIndex(zIndex)
        kept.zIndex = zIndex
        next.set(key, kept)
        return null
      }
      const el = overlayElement(html)
      const overlay = new naver.maps.Marker({ map, position, icon: { content: el, anchor: new naver.maps.Point(0, 0) }, zIndex })
      const drawn: Drawn = { overlay, el, zIndex, onClick }
      el.addEventListener('click', (e) => drawn.onClick(e))
      el.addEventListener('mouseenter', () => overlay.setZIndex(3000))
      el.addEventListener('mouseleave', () => overlay.setZIndex(drawn.zIndex))
      next.set(key, drawn)
      return el
    }

    // 넓은 배율: 단지 대신 지역 요약을 그린다. 화면 범위 안에 중심이 있는 지역만 올린다
    if (showsBuildings) drawBuildings()
    else if (regions && bounds) {
      regions.forEach((region) => {
        if (region.unit !== regionUnit) return
        if (region.latitude < Number(bounds.swLat) || region.latitude > Number(bounds.neLat)) return
        if (region.longitude < Number(bounds.swLng) || region.longitude > Number(bounds.neLng)) return
        // 가격은 그 지역에서 세대수가 가장 많은 평형대의 값이다. 최근 1년 거래가 없는 지역은 가격 자리를 비워 흐리게 그린다
        const none = region.averageAmount == null
        const price = none ? '-' : wonShort(region.averageAmount!)
        const title = none ? ' title="최근 1년 거래 없음"' : ` title="${pyOf(region.representativeArea!)}평(전용 ${region.representativeArea}㎡대) 최근 1년 평균"`
        put(latLng(region), `<div class="dk ${none ? 'none' : ''}"${title}><span>${escapeHtml(region.name)}</span><b>${price}</b></div>`, none ? 900 : 1000, () => zoomToRegion(map, region))
      })
    }

    before.forEach((drawn, key) => {
      if (next.has(key)) return
      drawn.el.classList.add('out')
      window.setTimeout(() => drawn.overlay.setMap(null), FADE_MS)
    })
    overlaysRef.current = next
    // 마우스를 올려 둔 조각이 내려갔으면(목록에서 단지를 골라 목록이 닫혔으면) 잊는다. 그래야 고른 단지의 카드가 이어서 뜬다
    setHovered((h) => (h && (!h.el.isConnected || h.el.closest('.ov.out')) ? null : h))
    setSelectedEl(selectedId == null ? null : mapEl.current!.querySelector<HTMLElement>(`.ov:not(.out) > .mk[data-building="${selectedId}"], .ov:not(.out) > .mk[data-members~="${selectedId}"]`))

    // 단지 단위: 단지마다 마커 하나. 기준 거리 안의 단지는 합쳐져 있다
    function drawBuildings() {
      // 고른 단지의 마커는 다른 마커 위로 올린다. 묶음 목록이 떠 있는 동안에는 그 묶음을 올린다
      const placed: Placed[] = bundles.map((members) => ({
        selected: openBundle == null ? members.some((x) => x.marker.id === selectedId) : members[0].marker.id === openBundle,
        members,
      }))
      // 고른 단지가 어느 묶음에도 없으면(평수 조건에 걸러졌으면) 따로 그린다
      if (selectedMarker && !bundles.some((members) => members.some((x) => x.marker.id === selectedId)))
        placed.push({ selected: openBundle == null, out: selectedMarker.areaPrices.length > 0, members: [{ marker: selectedMarker, stat: null }] })

      placed.forEach(({ selected, out, members }) => {
        const { marker: m, stat: st } = members[0]
        const zIndex = selected ? 2000 : 1000
        if (members.length === 1) {
          const body = st ? `<span>${pyOf(st.area)}평</span><b>${wonShort(st.price)}</b>` : `<b>${out ? '조건 밖' : '거래 없음'}</b>`
          // data-building 이 있는 조각에 마우스를 올리면 그 건물의 거리뷰 카드가 뜬다
          put(latLng(m), `<div class="mk ${st || out ? '' : 'none'}" data-building="${m.id}">${body}</div>`, st ? zIndex : zIndex - 500, () => select(m.id))
          return
        }
        // 묶인 단지들: 대표 단지의 가격을 단지 마커와 같은 모양으로 그리고 단지 수를 적는다. 누르면 목록이 뜬다
        // data-members 로 고른 단지가 든 묶음을 찾는다. 고른 단지의 거리뷰 카드를 그 묶음 위에 띄운다
        const html = `<div class="mk ${st ? '' : 'none'}" data-members="${members.map((x) => x.marker.id).join(' ')}"><span>${members.length}개 단지</span><b>${st ? wonShort(st.price) : '거래 없음'}</b></div>`
        put(latLng(m), html, st ? zIndex : zIndex - 500, () => setOpenBundle(openBundle === m.id ? null : m.id))
        // 폰 폭에서는 목록을 지도 위가 아니라 아래 시트로 띄운다
        if (openBundle !== m.id || mobile) return

        // 묶인 단지 목록
        const rows = members
          .map(({ marker, stat: s }, i) => {
            const households = marker.householdCount == null ? '' : ` · ${marker.householdCount.toLocaleString('ko-KR')}세대`
            return `<button data-i="${i}" data-building="${marker.id}"><span><b>${escapeHtml(buildingLabel(marker))}</b><small>${s ? `${pyOf(s.area)}평` : '거래 없음'}${households}</small></span><em>${s ? wonShort(s.price) : ''}</em></button>`
          })
          .join('')
        const list = put(latLng(m), `<div class="bundle-pop"><div class="bl"><div class="bl-head">${members.length}개 단지</div>${rows}</div></div>`, 2500, (e) => {
          const button = (e.target as HTMLElement).closest<HTMLElement>('button')
          if (button) select(members[Number(button.dataset.i)].marker.id)
        })
        // 목록 안에서 굴리거나 끌 때 지도가 따라 움직이지 않게 한다
        if (list) ['wheel', 'mousedown', 'touchstart', 'dblclick'].forEach((type) => list.addEventListener(type, (e) => e.stopPropagation()))
      })
    }
  }, [mapState, showsBuildings, regionUnit, regions, bounds, bundles, selectedId, selectedMarker, openBundle, select, mobile])

  // 단지를 고르면 그 자리를 강조하고 지도를 옮긴다
  // 고른 단지가 화면 범위 밖이면(검색으로 골랐거나 주소로 바로 열었으면) 마커 목록에 없으므로 상세 정보의 좌표로 찾아간다
  const selectedLat = selectedMarker?.latitude ?? detail?.latitude ?? null
  const selectedLng = selectedMarker?.longitude ?? detail?.longitude ?? null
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
      centeredIdRef.current = null
      return
    }
    // 좌표를 알게 되면 옮긴다. 같은 단지로는 한 번만 옮긴다
    if (selectedLat == null || selectedLng == null || centeredIdRef.current === selectedId) return
    centeredIdRef.current = selectedId
    // 동별 보기였다면 단지가 보이는 배율로 확대하고, 왼쪽 패널에 가려지지 않게 민다
    const position = new naver.maps.LatLng(selectedLat, selectedLng)
    // 배율을 바꿔야 하면 먼저 그 자리로 바로 옮긴다 (배율이 바뀌는 중에는 부드럽게 옮길 수 없다)
    if (map.getZoom() < BUILDING_ZOOM) {
      map.setZoom(SELECT_ZOOM)
      map.setCenter(position)
    }
    const projection = map.getProjection()
    const point = projection.fromCoordToOffset(position)
    map.panTo(projection.fromOffsetToCoord(new naver.maps.Point(point.x - (mobile ? 0 : PANEL_SHIFT), point.y)))
  }, [mapState, selectedId, selectedLat, selectedLng, mobile])

  // 고른 단지의 강조. 경계가 있으면 마커 목록에 없는 건물이어도 경계선을 그린다.
  // 경계가 없는 단지는 마커가 있을 때 세대수에 비례한 크기의 원으로 대신한다. 경계를 아직 모르거나 고른 단지가 없으면 지운다.
  // 마커 목록을 다시 받을 때마다 도형을 새로 만들지 않도록 원의 값은 숫자로 풀어서 본다.
  // 지도에 올린 도형을 곧바로 내리면 지워지지 않고 남는 일이 있어서, 그릴 것이 바뀔 때만 다시 그린다
  const circle = selectedBoundary === null && selectedMarker ? selectedMarker : null
  const circleLat = circle?.latitude ?? null
  const circleLng = circle?.longitude ?? null
  const circleRadius = circle ? 70 + (Math.min(circle.householdCount ?? 0, 3000) / 3000) * 110 : null
  useEffect(() => {
    if (mapState !== 'ready') return
    if (selectedBoundary) showShapes(toPolygons(selectedBoundary))
    else if (circleLat != null && circleLng != null && circleRadius != null) {
      showShapes([new naver.maps.Circle({ ...HIGHLIGHT, center: new naver.maps.LatLng(circleLat, circleLng), radius: circleRadius })])
    } else clearShapes()
  }, [mapState, selectedBoundary, circleLat, circleLng, circleRadius, showShapes, clearShapes])

  /** 폰 폭에서 시트로 띄울 묶음의 단지들 */
  const sheetMembers = mobile && openBundle != null ? bundles.find((members) => members[0].marker.id === openBundle) : undefined
  const sheetRef = useRef<HTMLDivElement>(null)
  // 시트가 올라오면 그 묶음의 마커가 시트에 가려지지 않게 지도를 올린다
  useEffect(() => {
    const map = mapRef.current
    const sheet = sheetRef.current?.querySelector<HTMLElement>('.sheet')
    const marker = mapEl.current?.querySelector<HTMLElement>(`.ov:not(.out) > .mk[data-members~="${openBundle}"]`)
    if (!map || !sheet || !marker) return
    const sheetTop = window.innerHeight - sheet.offsetHeight
    const bottom = marker.getBoundingClientRect().bottom
    if (bottom > sheetTop * SHEET_MARKER_AT) map.panBy(new naver.maps.Point(0, bottom - sheetTop * SHEET_MARKER_AT))
    // 묶음을 열 때 한 번만 옮긴다. 지도가 움직여 묶음이 다시 계산돼도 또 옮기지 않는다
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [openBundle, mobile])

  /** 지금 지도의 중심. 지도가 아직 없으면 null */
  const mapCenter = () => {
    const center = mapRef.current?.getCenter()
    return center ? { latitude: center.lat(), longitude: center.lng() } : null
  }

  /** 지역을 고르면 그 지역이 화면에 차는 배율로 옮긴다 */
  const goRegion = (region: SearchResult['regions'][number]) => {
    const map = mapRef.current
    if (!map) return
    select(null)
    zoomToRegion(map, region)
  }

  // 거리뷰 카드는 두 장이다. 고른 단지의 카드는 마우스가 어디에 있든 그 단지에 붙어 있고, 다른 마커에 올리면 그 건물의 카드가 하나 더 뜬다.
  // 묶음 목록이 떠 있는 동안에는 목록의 줄에 올렸을 때만 띄운다. 그러지 않으면 카드가 목록을 덮는다
  const selectedCard: StreetCardTarget | null = openBundle == null && selectedMarker && selectedEl ? { marker: selectedMarker, el: selectedEl } : null
  const hoveredCard: StreetCardTarget | null = openBundle != null ? (hovered?.el.closest('.bundle-pop') ? hovered : null) : hovered?.marker.id === selectedCard?.marker.id ? null : hovered
  // 카드가 띄우던 건물은 그 카드에 그대로 둔다. 마우스를 올려 뜬 카드의 건물을 누르면 그 카드가 고른 단지의 카드로 이어져서, 다시 펴지거나 사진을 다시 받지 않는다
  const [cardBuildings, setCardBuildings] = useState<CardBuildings>([null, null])
  const nextCardBuildings = keepCards(cardBuildings, [selectedCard, hoveredCard])
  if (nextCardBuildings[0] !== cardBuildings[0] || nextCardBuildings[1] !== cardBuildings[1]) setCardBuildings(nextCardBuildings)
  const cardOf = (buildingId: number | null) => [selectedCard, hoveredCard].find((card) => card != null && card.marker.id === buildingId) ?? null

  return (
    <div className={`map-screen${selectedId != null ? ' open' : ''}`}>
      <div className="mp-map" ref={mapEl} onMouseOver={hover} onMouseLeave={leave} />
      {!mobile && (
        <>
          {nextCardBuildings.map((buildingId, i) => {
            const target = cardOf(buildingId)
            return <StreetCard key={i} target={target} onLeave={target != null && target === hoveredCard ? leave : undefined} />
          })}
        </>
      )}
      <MapControls getMap={() => mapRef.current} />
      <div className="top">
        <SearchBox housingTypes={housingTypes} getCenter={mapCenter} onPickRegion={goRegion} onPickBuilding={select} />
        <MapFilters
          housingTypes={housingTypes}
          onHousingTypesChange={(next) => {
            // 열어 둔 건물이 고른 주거 형태에서 빠질 수 있어 닫는다
            select(null)
            setHousingTypes(next)
          }}
          dealKind={dealKind}
          onDealKindChange={setDealKind}
          pyLo={pyLo}
          pyHi={pyHi}
          onPyChange={(lo, hi) => {
            setPyLo(lo)
            setPyHi(hi)
          }}
        />
      </div>
      {/* 폰 폭의 묶음 목록. 줄을 누르면 그 단지가 열린다 */}
      <div ref={sheetRef}>
        {sheetMembers && (
          <BottomSheet key={openBundle} onClose={() => setOpenBundle(null)}>
            <div className="sheet-title">{sheetMembers.length}개 단지</div>
            <div className="sheet-list">
              {sheetMembers.map(({ marker, stat: s }) => (
                <button key={marker.id} onClick={() => select(marker.id)}>
                  <span>
                    <b>{buildingLabel(marker)}</b>
                    <small>{[s && `${pyOf(s.area)}평`, marker.householdCount != null && `${marker.householdCount.toLocaleString('ko-KR')}세대`].filter(Boolean).join(' · ')}</small>
                  </span>
                  {/* 거래가 없으면 가격 자리에 흐리게 적는다 */}
                  {s ? <em>{wonShort(s.price)}</em> : <em className="none">거래 없음</em>}
                </button>
              ))}
            </div>
          </BottomSheet>
        )}
      </div>
      {selectedId != null && (
        <BuildingPanel key={dealKind} buildingId={selectedId} dealKind={dealKind} area={selectedArea} onAreaChange={(area) => select(selectedId, area)} onClose={() => select(null)} />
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
