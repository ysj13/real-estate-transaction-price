import { useQuery, useQueryClient } from '@tanstack/react-query'
import { useCallback, useEffect, useMemo, useRef, useState } from 'react'
import { useLocation, useNavigate, useParams, useSearchParams } from 'react-router-dom'
import { fetchBuildingBoundary, fetchMapMarkers, fetchRegionSummaries, fetchBuilding } from '../api/client'
import type { MapBounds } from '../api/client'
import { BuildingPanel } from '../components/BuildingPanel'
import { DataSources, DataSourcesButton } from '../components/DataSources'
import { MapControls } from '../components/MapControls'
import { MapFilters } from '../components/MapFilters'
import { SearchBox } from '../components/SearchBox'
import { DRAG_PX, keepCards, MarkerCard } from '../components/MarkerCard'
import type { CardBuildings, MarkerCardTarget } from '../components/MarkerCard'
import { wonShort } from '../format'
import { createMarkerLayer } from '../markerLayer'
import type { MarkerLayer } from '../markerLayer'
import { loadNaverMaps, naverStyleId } from '../naverLoader'
import { DEAL_KINDS, DEFAULT_FILTER, escapeHtml, headlineText, isRangeFiltered, mergeMarkers, pyOf, stat, undealtMarker } from '../mapUtil'
import type { DealMarker, MapFilter, MarkerStat } from '../mapUtil'
import type { Boundary, DealKind, HousingType, MapMarker, RegionUnit, SearchResult, SinglePriceDealKind } from '../types'
import { serviceAreaBounds } from '../serviceArea'
import { useIsMobile } from '../useIsMobile'
import { useMapUnderClock } from '../useMapUnderClock'
import { usePageTitle } from '../usePageTitle'
import './MapPage.css'

/** 처음 보여 줄 위치: 강남구 가운데쯤 */
const START_CENTER = { lat: 37.4975, lng: 127.06 }
// 네이버 지도 배율(zoom)은 숫자가 클수록 확대다. GL 방식 지도 기준이다 (같은 숫자에서 일반 방식보다 두 배 크게 그린다).
// GL 방식은 배율이 소수로도 멈추므로(휠 한 칸에 0.15 쯤) 경계를 정수 사이에 둔다.
// 아래 배율 이상은 단지, 11.5 이상은 법정동, 8.5 이상은 시군구, 그보다 넓으면 시도 요약을 그린다. 한 화면에는 한 종류만 그린다
/**
 * 단지를 그리기 시작하는 배율: 화면에 법정동이 한두 개 들어오는 배율이다. 폰은 화면이 좁아 한 단계 넓게 봐야 같은 넓이가 들어온다.
 * 이유: 더 넓은 화면에서 단지를 그리면 빌라가 많은 동네에서 마커가 수천 개라 겹쳐서 읽을 수 없고, 폰에 PC 의 배율을 쓰면 동 이름이 하나도 없는 화면이 자주 나온다
 */
const BUILDING_ZOOM = { pc: 14.75, mobile: 13.75 }
const DONG_ZOOM = 11.5
const SIGUNGU_ZOOM = 8.5
/** 지역 마커를 누르면 한 단계 아래가 보이는 이 배율까지 확대한다 */
const REGION_ZOOM_TO: Record<RegionUnit, number> = { SIDO: 10, SIGUNGU: 13, DONG: 16 }
/** 지역 마커를 눌렀을 때 그 지역으로 확대해 들어가는 시간 (ms) */
const REGION_ZOOM_MS = 700
/** 조회 범위를 이 간격(도)의 눈금에 맞춰 바깥으로 넓힌다. 조금 움직여서는 다시 조회하지 않게 된다 */
const BOUNDS_GRID = 0.02
/** 단지 마커는 화면과 그 둘레(화면 너비·높이의 이 비율만큼)에 드는 것만 지도에 올린다. 이유: 조회 범위는 화면보다 훨씬 넓어서, 받은 단지를 다 올리면 보이지 않는 마커 수천 개를 그리게 된다 */
const DRAW_MARGIN = 0.25
/** 마우스를 움직여 마커에 올린 뒤 요약 카드를 띄우기까지 기다리는 시간 (ms). 눈에는 바로 뜨는 것으로 보이면서, 스쳐 지나가는 마커의 카드가 떴다 바로 사라져 깜빡이지 않을 만큼이다 */
const HOVER_REST = 50
/** 마커에 마우스가 이만큼(ms) 머물면 그 단지를 보려는 것으로 본다. 지도가 움직여 마커가 마우스 밑으로 온 때 요약 카드를 띄우는 일과, 패널이 쓸 정보를 미리 받는 일은 이만큼 기다린다 */
const HOVER_STAY = 250
/** 마커의 쌓는 순서: 고른 단지의 마커와, 마우스를 올린 지역 마커. 단지 마커는 큰 단지부터 그 아래에 차례로 쌓인다 */
const SELECTED_Z_INDEX = 100000
const HOVERED_Z_INDEX = 200000
const START_ZOOM = 16
/** 가장 크게 확대한 배율 */
const MAX_ZOOM = 18
/** 단지를 고르면 적어도 이 배율까지 확대한다 */
const SELECT_ZOOM = 16
/** 지도가 이 시간(ms) 동안 움직이지 않으면 멈춘 것으로 본다 */
const SETTLE_MS = 150
/** 지도를 끌어 옮기는 동안에는 이 간격(ms)으로 조회 범위를 읽는다 */
const MOVE_MS = 200
/** 왼쪽 패널이 가리는 너비의 절반. 단지를 열 때 남은 지도 영역 가운데로 밀어 준다. 폰 폭에서는 단지 화면이 지도를 다 덮으므로 밀지 않는다 */
const PANEL_SHIFT = 200
/**
 * 폰의 시계 줄에 까는 색. 시계 줄은 브라우저의 자리라 지도를 그릴 수 없어서, 지도의 평균 색을 깔아 흰 띠로 끊겨 보이지 않게 한다. 지도 스타일을 바꾸면 다시 잰다.
 * 단지 화면은 지도를 다 덮으므로 그 바탕색을 깐다. 같은 색을 MapPage.css 의 body 에도 적으므로 같이 바꾼다
 */
const STATUS_BAR_COLOR = { map: '#e5e6e3', panel: '#ffffff' }
/** 지도에 그리는 단지와, 그 마커에 적을 값. 지금 조건에 맞는 평형이 없으면 stat 이 null 이다 */
interface Shown {
  marker: DealMarker
  stat: MarkerStat | null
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
/** 단지 마커를 올리는 범위 */
interface DrawArea {
  south: number
  west: number
  north: number
  east: number
}
/** 마커를 올릴 범위. 화면이 앞서 정한 범위 안에 있으면 그대로 두고, 벗어났으면 화면에 둘레를 더해 새로 정한다. 배율이 바뀌었으면 늘 새로 정한다 */
function drawAreaOfMap(map: naver.maps.Map, previous: DrawArea | null): DrawArea {
  const bounds = map.getBounds()
  const [south, west, north, east] = [bounds.getSW().lat(), bounds.getSW().lng(), bounds.getNE().lat(), bounds.getNE().lng()]
  if (previous && south >= previous.south && west >= previous.west && north <= previous.north && east <= previous.east) return previous
  const [height, width] = [(north - south) * DRAW_MARGIN, (east - west) * DRAW_MARGIN]
  return { south: south - height, west: west - width, north: north + height, east: east + width }
}
/** 고른 단지의 경계선과 안쪽 채움. 대표색(MapPage.css 의 --accent)이다. 지도 위에서 대표색을 쓰는 곳은 고른 단지 하나뿐이다 */
const HIGHLIGHT = { strokeColor: '#f3a340', strokeWeight: 2, strokeOpacity: 1, fillColor: '#f3a340', fillOpacity: 0.18 }
const latLng = (m: { latitude: number; longitude: number }) => new naver.maps.LatLng(m.latitude, m.longitude)
interface RegionPlace {
  unit: RegionUnit
  latitude: number
  longitude: number
}
/** 지역 마커를 누르면 한 단계 아래가 보이는 배율로 부드럽게 확대해 들어간다 */
function zoomIntoRegion(map: naver.maps.Map, region: RegionPlace) {
  map.morph(latLng(region), REGION_ZOOM_TO[region.unit], { duration: REGION_ZOOM_MS })
}
/** 검색한 지역으로 바로 옮긴다. 화면에 보이는 지역 마커와 달리 멀리 있을 수 있어, 부드럽게 옮기면 지나가는 곳의 지도를 받느라 빈 화면이 보인다 */
function jumpToRegion(map: naver.maps.Map, region: RegionPlace) {
  map.setZoom(REGION_ZOOM_TO[region.unit])
  map.setCenter(latLng(region))
}
/** GeoJSON 경계([경도, 위도])를 지도 도형으로 바꾼다. 떨어진 땅마다 도형 하나씩 */
const toPolygons = (b: Boundary) => b.coordinates.map((rings) => new naver.maps.Polygon({ ...HIGHLIGHT, paths: rings.map((ring) => ring.map(([lng, lat]) => new naver.maps.LatLng(lat, lng))) }))

/** 마커 조각이 서서히 사라지는 데 걸리는 시간 (ms). MapPage.css 의 .ov.out 과 같아야 한다 */
const FADE_MS = 300

/**
 * 지도에 올라 있는 마커 조각 하나.
 * 다시 그릴 때 같은 것을 가리키는 조각은 그대로 두므로, 그때마다 달라지는 내용(html)과 순서(zIndex), 누름 동작은 여기에 적어 두고 바꿔 끼운다
 */
interface Drawn {
  el: HTMLElement
  html: string
  zIndex: number
  onClick: (e: MouseEvent) => void
}

/** 좌표 한 점에 붙는 마커 조각을 만든다. 크기가 없는 틀 안에 내용을 넣어 내용이 스스로 자리를 잡게 한다. 새로 만든 조각은 서서히 나타난다 */
function overlayElement(html: string): HTMLElement {
  const el = document.createElement('div')
  el.className = 'ov in'
  el.innerHTML = html
  // 다 나타나면 표시를 뗀다. 붙여 두면 지도가 움직일 때 마커 층을 감췄다 보이면서 모든 조각이 다시 서서히 나타나 깜빡인다
  el.addEventListener('animationend', (e) => {
    if (e.target === el) el.classList.remove('in')
  })
  return el
}

/** 한 거래 유형으로 받은 단지 목록과, 그것을 받은 조회 범위 */
interface LoadedMarkers {
  bounds: MapBounds
  markers: MapMarker[]
}

/**
 * 화면 범위에서 한 거래 유형의 거래가 있는 단지를 받는다. 받은 범위를 목록과 같이 돌려준다.
 * 범위만 바뀌어 다시 받는 동안에는 앞서 받은 것을 그대로 돌려준다. 주거 형태가 바뀌면 앞의 것은 다른 조건의 값이라 돌려주지 않는다.
 * 유형마다 useQuery 를 따로 부른다. 이유: useQueries 는 조회 열쇠가 바뀌면 앞서 받은 것을 넘겨주지 않아, 범위가 바뀔 때마다 마커가 모두 사라졌다 다시 나타난다
 */
function useMarkerQuery(bounds: MapBounds | null, housingTypes: HousingType[], dealKind: DealKind, enabled: boolean) {
  return useQuery({
    queryKey: ['map-markers', bounds, housingTypes, dealKind] as const,
    queryFn: async ({ signal }): Promise<LoadedMarkers> => ({ bounds: bounds!, markers: await fetchMapMarkers(bounds!, housingTypes, dealKind, true, signal) }),
    enabled: bounds != null && enabled,
    placeholderData: (previous, previousQuery) => (previousQuery?.queryKey[2] === housingTypes ? previous : undefined),
    staleTime: 60_000,
  })
}

export function MapPage() {
  /** 필터에서 고른 것: 주거 형태, 거래 유형, 평수와 가격의 범위. 지도와 검색이 이 주거 형태로 조회하고, 단지 화면은 이 거래 유형 중 마커에 적힌 것으로 열린다 */
  const [filter, setFilter] = useState<MapFilter>(DEFAULT_FILTER)
  const { housingTypes, dealKinds } = filter
  /** 폰 폭인가. 요약 카드는 띄우지 않는다 */
  const mobile = useIsMobile()
  useMapUnderClock(mobile)
  /** 지금 배율. 배율이 바뀌면 다시 그린다 */
  const [zoom, setZoom] = useState(START_ZOOM)
  /** 조회 범위. 지도가 멈출 때마다 바뀐다. 지도를 만들기 전에는 null */
  const [bounds, setBounds] = useState<MapBounds | null>(null)
  /** 단지 마커를 올리는 범위. 조회 범위보다 좁다. 지도를 만들기 전에는 null */
  const [drawArea, setDrawArea] = useState<DrawArea | null>(null)
  /** 단지를 그리는 배율인가. 아니면 조회하지 않는다 */
  const buildingZoom = mobile ? BUILDING_ZOOM.mobile : BUILDING_ZOOM.pc
  const showsBuildings = zoom >= buildingZoom
  // 화면 범위의 단지. 고른 거래 유형마다 따로 받아 건물 번호로 합친다. 유형마다 그 거래가 있는 단지만 받는다.
  // 이유: 거래 없는 단지가 절반을 넘어 지도를 덮고 조회가 느려진다. 유형마다 따로 받으면 유형을 켜고 끌 때 이미 받은 것은 다시 받지 않는다.
  // 아직 받지 못한 유형이 있으면 받은 유형만으로 먼저 그린다
  const markerQueries = {
    SALE: useMarkerQuery(bounds, housingTypes, 'SALE', showsBuildings && dealKinds.includes('SALE')),
    JEONSE: useMarkerQuery(bounds, housingTypes, 'JEONSE', showsBuildings && dealKinds.includes('JEONSE')),
    MONTHLY_RENT: useMarkerQuery(bounds, housingTypes, 'MONTHLY_RENT', showsBuildings && dealKinds.includes('MONTHLY_RENT')),
  }
  const saleMarkers = markerQueries.SALE.data
  const jeonseMarkers = markerQueries.JEONSE.data
  const monthlyRentMarkers = markerQueries.MONTHLY_RENT.data
  /** 고른 거래 유형 중 받아 둔 것들. 조회 결과가 바뀔 때만 다시 합친다 */
  const loaded = useMemo(() => {
    const received = { SALE: saleMarkers, JEONSE: jeonseMarkers, MONTHLY_RENT: monthlyRentMarkers }
    return dealKinds.flatMap((dealKind) => (received[dealKind] ? [{ dealKind, ...received[dealKind] }] : []))
  }, [dealKinds, saleMarkers, jeonseMarkers, monthlyRentMarkers])
  const data = useMemo(() => (loaded.length ? mergeMarkers(loaded) : undefined), [loaded])
  const pickedQueries = dealKinds.map((dealKind) => markerQueries[dealKind])
  const isFetching = pickedQueries.some((query) => query.isFetching)
  const isError = pickedQueries.some((query) => query.isError)
  // 넓은 배율에서 단지 대신 그리는 지역 요약. 단위마다 한 번만 받아 둔다.
  // 가격은 고른 거래 유형 중 숫자 하나로 적는 첫 번째(매매 → 전세)의 것이다. 월세만 골랐으면 가격 없이 지역 이름만 그린다 (지역 목록은 매매의 것을 받아 쓴다)
  const regionUnit: RegionUnit | null = showsBuildings ? null : zoom >= DONG_ZOOM ? 'DONG' : zoom >= SIGUNGU_ZOOM ? 'SIGUNGU' : 'SIDO'
  const regionDealKind = dealKinds.find((kind): kind is SinglePriceDealKind => kind !== 'MONTHLY_RENT')
  const regionQuery = useQuery({
    queryKey: ['region-summaries', regionUnit, housingTypes, regionDealKind ?? 'SALE'],
    queryFn: () => fetchRegionSummaries(regionUnit!, housingTypes, regionDealKind ?? 'SALE'),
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
  // 고른 단지를 열지 못했으면(없는 단지, 받기 실패) 앞서 본 단지의 제목이 남지 않게 사이트 제목으로 돌린다
  usePageTitle(selectedId == null || detailQuery.isError ? null : detail?.pageTitle)
  // 지도에 그릴 단지. 고른 단지가 받아 둔 범위와 주거 형태에 드는데 받은 목록에 없으면 거래가 없는 단지이므로, 그 단지 하나만 거래 없는 마커로 더한다.
  // 이유: 검색으로 거래 없는 단지를 열었을 때 지도에 아무것도 없으면 어디인지 알 수 없다.
  // 지금 화면이 아니라 목록을 받은 범위로 따진다. 그래서 다음 범위를 받는 동안에도 그 마커가 내려갔다 올라오지 않는다. 고른 유형을 다 받기 전에는 거래가 없다고 말할 수 없어 더하지 않는다
  const markers = useMemo(() => {
    const list = data ?? []
    if (!detail || loaded.length < dealKinds.length || detail.latitude == null || detail.longitude == null) return list
    const { id, name, legalDongName, jibun, householdCount, approvedDate, latitude, longitude } = detail
    const inside = loaded.every(({ bounds: b }) => latitude >= Number(b.swLat) && latitude <= Number(b.neLat) && longitude >= Number(b.swLng) && longitude <= Number(b.neLng))
    if (!inside || !housingTypes.includes(detail.housingType) || list.some((m) => m.id === id)) return list
    return [...list, undealtMarker({ id, name, legalDongName, jibun, householdCount, approvedDate, latitude, longitude })]
  }, [data, loaded, dealKinds, detail, housingTypes])
  const byId = useMemo(() => new Map(markers.map((m) => [m.id, m])), [markers])
  /** 고른 단지의 마커. 화면 범위 밖이거나 지도가 조회하지 않는 주거 형태의 건물이면 없다 */
  const selectedMarker = selectedId == null ? undefined : byId.get(selectedId)

  /** 평수나 가격 조건이 걸려 있는가 */
  const filtering = isRangeFiltered(filter)
  /** 마커에 적을 값. 조건에 맞는 평형이 없으면(조건 밖인데 고른 단지라 그리는 것이면) 조건 없이 고른 대표 평형의 값이다. 거래가 없으면 null */
  const shownStat = useCallback((marker: DealMarker) => stat(marker, dealKinds, filter.ranges) ?? stat(marker, dealKinds), [dealKinds, filter.ranges])

  /** 지도 준비 상태. 네이버 지도 SDK 를 불러와 지도를 만든 뒤에 ready 가 된다 */
  const [mapState, setMapState] = useState<'loading' | 'ready' | 'failed'>('loading')
  /** 마우스를 올려 둔 건물과 그 마커 조각. 요약 카드를 띄운다 */
  const [hovered, setHovered] = useState<MarkerCardTarget | null>(null)
  /** 고른 단지의 마커 조각. 고른 단지의 카드는 마우스가 떠나도 남겨 둔다 */
  const [selectedEl, setSelectedEl] = useState<HTMLElement | null>(null)
  const hoverTimer = useRef(0)
  /** 마지막으로 움직였을 때의 마우스 자리 */
  const mouseRef = useRef({ x: 0, y: 0 })
  const queryClient = useQueryClient()

  const mapEl = useRef<HTMLDivElement>(null)
  const mapRef = useRef<naver.maps.Map | null>(null)
  /** 지금 지도에 올라가 있는 마커 조각들 (열쇠는 자리와 내용) / 강조선들 */
  const overlaysRef = useRef(new Map<string, Drawn>())
  /** 마커 조각을 담는 층 */
  const layerRef = useRef<MarkerLayer | null>(null)
  /** 요약 카드가 마커를 따라다니게 한다. 카드는 마커가 있어야 뜨므로 그때는 층이 있다 */
  const onMarkersMove = useCallback((listener: () => void) => layerRef.current!.onMove(listener), [])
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

  /** 단지를 연다. 면적은 지정값 → 지금 조건의 대표 면적 → 조건 없는 대표 면적 순으로 고른다. null 이면 닫는다 */
  const select = useCallback(
    (id: number | null, area?: number) => {
      if (id == null) {
        if (opened) navigate(-1)
        else navigate('/', { replace: true })
        return
      }
      const m = byId.get(id)
      const picked = area ?? (m ? shownStat(m)?.area : undefined)
      // 단지가 열려 있지 않을 때만 방문 기록에 쌓는다. 그래야 뒤로 가기 한 번에 지도로 돌아온다
      const stacks = selectedId == null
      navigate(`/buildings/${id}${picked == null ? '' : `?area=${picked}`}`, { replace: !stacks, state: { opened: stacks || opened } })
    },
    [byId, shownStat, navigate, selectedId, opened],
  )

  // 평형 없이 연 단지(검색으로 골랐거나 단지 주소로 바로 들어온 것)는 마커가 오면 마커에 적힌 평형을 주소에 적는다.
  // 이유: 거래 유형을 여럿 골랐거나 가격 조건을 걸었으면 패널이 받은 거래만으로는 마커가 고른 평형을 알 수 없다. 고른 유형을 다 받기 전에는 마커의 평형이 바뀔 수 있어 기다린다
  const markerArea = selectedMarker && loaded.length === dealKinds.length ? shownStat(selectedMarker)?.area : undefined
  useEffect(() => {
    if (selectedId != null && selectedArea == null && markerArea != null) navigate(`/buildings/${selectedId}?area=${markerArea}`, { replace: true, state: location.state })
  }, [selectedId, selectedArea, markerArea, navigate, location.state])

  /**
   * 단지 마커에 마우스를 올리면 그 건물의 요약 카드를 띄우고, 벗어나면 내린다.
   * 마우스는 그대로인데 지도가 움직여(확대·축소) 마커가 마우스 밑으로 왔거나 지도를 끄는 중이면 더 오래 머물러야 띄운다. 이유: 지나가는 마커마다 카드가 번쩍인다
   */
  const hover = (e: React.MouseEvent) => {
    const el = (e.target as HTMLElement).closest<HTMLElement>('[data-building]')
    // 한 마커 안에서 글자 사이를 옮겨 다닌 것은 새로 올린 것이 아니다
    if (el?.contains(e.relatedTarget as Node | null)) return
    const marker = el ? byId.get(Number(el.dataset.building)) : undefined
    window.clearTimeout(hoverTimer.current)
    if (!el || !marker) return setHovered(null)
    if (marker.id === hovered?.marker.id) return
    const moved = e.clientX !== mouseRef.current.x || e.clientY !== mouseRef.current.y
    hoverTimer.current = window.setTimeout(() => setHovered({ marker, el }), moved && e.buttons === 0 ? HOVER_REST : HOVER_STAY)
  }
  // 카드가 뜬 채로 머물면 누를 때 패널이 바로 열리도록 패널이 쓸 건물 정보를 미리 받아 둔다. 스쳐 지나간 단지의 것은 받지 않는다
  const hoveredId = hovered?.marker.id
  useEffect(() => {
    if (hoveredId == null) return
    const timer = window.setTimeout(() => void queryClient.prefetchQuery({ queryKey: ['building', hoveredId], queryFn: () => fetchBuilding(hoveredId) }), HOVER_STAY)
    return () => window.clearTimeout(timer)
  }, [hoveredId, queryClient])
  /** 마우스가 지도나 카드를 벗어나면 카드를 내린다. 지도와 카드 사이를 오갈 때는 두고, 지도로 돌아온 뒤는 hover 가 정한다 */
  const leave = (e: React.MouseEvent) => {
    window.clearTimeout(hoverTimer.current)
    const to = e.relatedTarget
    if (to instanceof Element && (to.closest('.mc-card') || mapEl.current?.contains(to))) return
    setHovered(null)
  }

  // 지도에 그릴 단지와 쌓는 순서. 가까운 단지를 묶거나 가리지 않고 모두 그린다. 마커가 겹치면 앞에 온 단지가 위에 온다.
  // 이유: 가깝다는 것만으로 한 마커로 묶으면 서로 관련 없는 건물이 한 단지처럼 읽힌다
  const shown = useMemo(() => {
    const candidates: Shown[] = []
    markers.forEach((marker) => {
      const st = stat(marker, dealKinds, filter.ranges)
      // 거래가 없는 단지(검색으로 연 단지)도 그린다. 평수나 가격 조건을 걸었을 때는 조건에 맞는 단지만 남긴다
      if (st || (!filtering && !stat(marker, dealKinds))) candidates.push({ marker, stat: st })
    })
    // 가격이 있는 단지가 먼저, 그 안에서는 큰 단지가 앞에 온다: 세대수, 세대수를 모르면 거래 건수로 견준다. 앞에 온 단지의 마커가 위에 쌓인다
    const deals = (m: DealMarker) => dealKinds.reduce((sum, kind) => sum + m.deals[kind].reduce((n: number, a: { dealCount: number }) => n + a.dealCount, 0), 0)
    candidates.sort(
      (a, b) => Number(b.stat != null) - Number(a.stat != null) || (b.marker.householdCount ?? 0) - (a.marker.householdCount ?? 0) || deals(b.marker) - deals(a.marker) || a.marker.id - b.marker.id,
    )
    return candidates
  }, [markers, dealKinds, filter.ranges, filtering])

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
        // 움직임이나 확대·축소가 멈추면 그 화면의 배율과 범위를 읽는다. 움직이는 도중의 값은 따라가지 않는다.
        // (GL 방식 지도의 idle 은 타일을 다 받은 뒤에야 와서 몇 초씩 늦다. 그래서 범위가 바뀌는 신호가 잠잠해지기를 기다린다)
        // 눈금에 맞춘 범위가 같으면 다시 조회하지 않는다
        const syncBounds = () => {
          const next = boundsOfMap(created)
          setBounds((prev) => (prev && prev.swLat === next.swLat && prev.swLng === next.swLng && prev.neLat === next.neLat && prev.neLng === next.neLng ? prev : next))
        }
        let settledZoom = created.getZoom()
        const sync = () => {
          const zoomed = created.getZoom() !== settledZoom
          settledZoom = created.getZoom()
          setZoom(settledZoom)
          syncBounds()
          setDrawArea((prev) => drawAreaOfMap(created, zoomed ? null : prev))
        }
        // 배율은 그대로 두고 옮기기만 하는 동안에는 범위를 가끔 읽어, 새로 드러나는 곳의 단지를 멈추기 전에 받기 시작한다.
        // 배율이 바뀌는 도중에는 읽지 않는다. 축소하는 도중의 넓은 범위로 단지를 조회하게 된다
        let moved = 0
        naver.maps.Event.addListener(created, 'bounds_changed', () => {
          const now = Date.now()
          if (created.getZoom() === settledZoom && now - moved >= MOVE_MS) {
            moved = now
            syncBounds()
            setDrawArea((prev) => drawAreaOfMap(created, prev))
          }
          window.clearTimeout(settle)
          settle = window.setTimeout(sync, SETTLE_MS)
        })
        sync()
        mapRef.current = created
        layerRef.current = createMarkerLayer(created)
        // 지도가 첫 화면을 그릴 준비를 마친 뒤에 준비됐다고 알린다. 그 전에 옮기라고 하면(panTo) 지도가 듣지 않아서,
        // 단지 주소로 바로 들어왔을 때 단지 정보가 지도보다 먼저 오면 지도가 그 단지로 가지 않는다
        const ready = naver.maps.Event.addListener(created, 'init', () => {
          naver.maps.Event.removeListener(ready)
          if (!canceled) setMapState('ready')
        })
      })
      .catch(() => {
        if (!canceled) setMapState('failed')
      })
    return () => {
      canceled = true
      window.clearTimeout(settle)
      overlaysRef.current = new Map()
      shapesRef.current = []
      layerRef.current = null
      mapRef.current = null
      map?.destroy()
    }
    // 지도는 한 번만 만든다. 폰 폭 여부는 만들 때의 값을 쓴다
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [])

  // 지금 배율과 필터에 맞게 마커를 다시 그린다.
  // 달라진 조각만 넣고 뺀다: 같은 것(같은 단지의 마커, 같은 지역)을 가리키는 조각은 그대로 두고 내용이 달라졌으면 내용만 바꾼다.
  // 새 조각은 서서히 나타나고, 없어진 조각은 서서히 사라진 뒤 지도에서 내린다.
  // 이유: 내용으로 조각을 가리면 값이 바뀔 때마다 같은 자리의 마커가 사라졌다 나타나 깜빡인다
  useEffect(() => {
    const map = mapRef.current
    const layer = layerRef.current
    if (mapState !== 'ready' || !map || !layer) return
    const before = overlaysRef.current
    const next = new Map<string, Drawn>()

    /** 마커 조각을 지도에 올린다. key 는 조각이 가리키는 것이다 */
    const put = (key: string, place: { latitude: number; longitude: number }, html: string, zIndex: number, onClick: (e: MouseEvent) => void) => {
      const kept = before.get(key)
      if (kept) {
        kept.onClick = onClick
        if (kept.html !== html) kept.el.innerHTML = html
        kept.html = html
        if (kept.zIndex !== zIndex) kept.el.style.zIndex = String(zIndex)
        kept.zIndex = zIndex
        next.set(key, kept)
        return
      }
      const el = overlayElement(html)
      const drawn: Drawn = { el, html, zIndex, onClick }
      el.style.zIndex = String(zIndex)
      // 마커를 잡고 지도를 끌었다 놓은 것은 누른 것이 아니다
      let pressed = { x: 0, y: 0 }
      el.addEventListener('mousedown', (e) => (pressed = { x: e.clientX, y: e.clientY }))
      el.addEventListener('click', (e) => {
        if (Math.hypot(e.clientX - pressed.x, e.clientY - pressed.y) <= DRAG_PX) drawn.onClick(e)
      })
      // 지역 마커는 마우스를 올리면 다른 마커 위로 올라온다. 단지 마커는 요약 카드가 덮으므로 올리지 않는다. 올리면 마우스가 스칠 때마다 가려져 있던 마커가 앞으로 나왔다 들어가 깜빡인다
      if (!showsBuildings) {
        el.addEventListener('mouseenter', () => (el.style.zIndex = String(HOVERED_Z_INDEX)))
        el.addEventListener('mouseleave', () => (el.style.zIndex = String(drawn.zIndex)))
      }
      layer.add(el, place)
      next.set(key, drawn)
    }

    // 넓은 배율: 단지 대신 지역 요약을 그린다. 화면 범위 안에 중심이 있는 지역만 올린다
    if (showsBuildings) drawBuildings()
    else if (regions && bounds) {
      regions.forEach((region) => {
        if (region.unit !== regionUnit) return
        const key = `region:${region.unit}:${region.latitude},${region.longitude}`
        if (region.latitude < Number(bounds.swLat) || region.latitude > Number(bounds.neLat)) return
        if (region.longitude < Number(bounds.swLng) || region.longitude > Number(bounds.neLng)) return
        // 월세만 골랐으면 지역의 값 하나로 적을 가격이 없어 이름만 그린다
        if (!regionDealKind) {
          put(key, region, `<div class="dk" title="월세는 단지가 보이는 배율에서 볼 수 있습니다"><span>${escapeHtml(region.name)}</span></div>`, 1000, () => zoomIntoRegion(map, region))
          return
        }
        // 가격은 그 지역에서 세대수가 가장 많은 평형대의 값이다. 최근 1년 거래가 없는 지역은 가격 자리를 비워 흐리게 그린다.
        // 거래 유형을 여럿 골랐을 때만 어느 유형의 값인지 앞에 한 글자를 붙인다 (마커와 같다)
        const none = region.averageAmount == null
        const prefix = dealKinds.length > 1 ? `${DEAL_KINDS.find((d) => d.kind === regionDealKind)!.short} ` : ''
        const price = none ? '-' : `${prefix}${wonShort(region.averageAmount!)}`
        const title = none ? ' title="최근 1년 거래 없음"' : ` title="${pyOf(region.representativeArea!)}평(전용 ${region.representativeArea}㎡대) 최근 1년 평균"`
        put(key, region, `<div class="dk ${none ? 'none' : ''}"${title}><span>${escapeHtml(region.name)}</span><b>${price}</b></div>`, none ? 900 : 1000, () => zoomIntoRegion(map, region))
      })
    }

    const gone = [...before].filter(([key]) => !next.has(key)).map(([, drawn]) => drawn.el)
    gone.forEach((el) => el.classList.add('out'))
    // 한꺼번에 내린다. 하나씩 따로 내리면 그때마다 브라우저가 화면을 다시 그린다
    if (gone.length) window.setTimeout(() => layer.remove(gone), FADE_MS)
    overlaysRef.current = next
    // 마우스를 올려 둔 조각의 내용이 바뀌었으면 그 건물의 새 조각으로 잇고, 조각이 내려갔으면 잊는다
    setHovered((h) => {
      if (!h || (h.el.isConnected && !h.el.closest('.ov.out'))) return h
      const el = mapEl.current!.querySelector<HTMLElement>(`.ov:not(.out) [data-building="${h.marker.id}"]`)
      return el ? { marker: h.marker, el } : null
    })
    setSelectedEl(selectedId == null ? null : mapEl.current!.querySelector<HTMLElement>(`.ov:not(.out) > .mk[data-building="${selectedId}"]`))

    // 단지 단위: 단지마다 마커 하나. 화면 근처의 단지만 올린다. 고른 단지는 멀어져도 남겨 둔다 (내리면 요약 카드도 같이 사라진다)
    function drawBuildings() {
      if (!drawArea) return
      const near = (m: DealMarker) => m.latitude >= drawArea.south && m.latitude <= drawArea.north && m.longitude >= drawArea.west && m.longitude <= drawArea.east
      // 고른 단지가 그릴 단지에 없으면(평수·가격 조건에 걸러졌으면) 더해서 그린다. 값은 조건 없이 고른 대표 평형의 것이다
      const drawn = selectedMarker && !shown.some((x) => x.marker.id === selectedId) ? [...shown, { marker: selectedMarker, stat: shownStat(selectedMarker) }] : shown
      drawn.forEach(({ marker: m, stat: st }, i) => {
        if (m.id !== selectedId && !near(m)) return
        // 고른 단지의 마커는 다른 마커 위로 올린다. 나머지는 앞에 온(큰) 단지일수록 위에 온다
        const zIndex = m.id === selectedId ? SELECTED_Z_INDEX : drawn.length - i
        // 마커는 한 줄이다: 고른 거래 유형 중 대표 평형에 값이 있는 첫 번째. 나머지 유형의 값은 요약 카드에 적는다
        const body = st ? `<span>${st.py}평</span><b>${headlineText(st, dealKinds)}</b>` : '<b>거래 없음</b>'
        // data-building 이 있는 조각에 마우스를 올리면 그 건물의 요약 카드가 뜬다
        put(`marker:${m.id}`, m, `<div class="mk ${st ? '' : 'none'}" data-building="${m.id}">${body}</div>`, zIndex, () => select(m.id))
      })
    }
  }, [mapState, showsBuildings, regionUnit, regions, regionDealKind, dealKinds, bounds, drawArea, shown, shownStat, selectedId, selectedMarker, select])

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
    if (map.getZoom() < buildingZoom) {
      map.setZoom(SELECT_ZOOM)
      map.setCenter(position)
    }
    const projection = map.getProjection()
    const point = projection.fromCoordToOffset(position)
    map.panTo(projection.fromOffsetToCoord(new naver.maps.Point(point.x - (mobile ? 0 : PANEL_SHIFT), point.y)))
  }, [mapState, selectedId, selectedLat, selectedLng, mobile, buildingZoom])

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
    jumpToRegion(map, region)
  }

  // 요약 카드는 두 장이다. 고른 단지의 카드는 마우스가 어디에 있든 그 단지에 붙어 있고, 다른 마커에 올리면 그 건물의 카드가 하나 더 뜬다.
  // 단지를 고른 직후에는 selectedEl 이 아직 전에 고른 단지의 조각이다. 그 조각에는 카드를 붙이지 않는다. 붙이면 카드가 전에 고른 단지의 자리에 잠깐 떴다가 제자리로 옮겨 간다
  const selectedCard: MarkerCardTarget | null = selectedMarker && selectedEl?.dataset.building === String(selectedId) ? { marker: selectedMarker, el: selectedEl } : null
  const hoveredCard: MarkerCardTarget | null = hovered?.marker.id === selectedCard?.marker.id ? null : hovered
  // 카드가 띄우던 건물은 그 카드에 그대로 둔다. 마우스를 올려 뜬 카드의 건물을 누르면 그 카드가 고른 단지의 카드로 이어져서 자리가 바뀌지 않는다
  const [cardBuildings, setCardBuildings] = useState<CardBuildings>([null, null])
  const nextCardBuildings = keepCards(cardBuildings, [selectedCard, hoveredCard])
  if (nextCardBuildings[0] !== cardBuildings[0] || nextCardBuildings[1] !== cardBuildings[1]) setCardBuildings(nextCardBuildings)
  const cardOf = (buildingId: number | null) => [selectedCard, hoveredCard].find((card) => card != null && card.marker.id === buildingId) ?? null

  const statusBarColor = mobile ? STATUS_BAR_COLOR[selectedId == null ? 'map' : 'panel'] : undefined

  return (
    <div className={`map-screen${selectedId != null ? ' open' : ''}`} onMouseMove={(e) => (mouseRef.current = { x: e.clientX, y: e.clientY })}>
      {/* 사파리는 iOS 26 부터 theme-color 를 읽지 않고 페이지의 바탕색을 쓴다. 그 색은 MapPage.css 의 body 에 준다 */}
      {statusBarColor && <meta name="theme-color" content={statusBarColor} />}
      <div className="mp-map" ref={mapEl} onMouseOver={hover} onMouseLeave={leave} />
      {!mobile && (
        <>
          {nextCardBuildings.map((buildingId, i) => {
            const target = cardOf(buildingId)
            return (
              <MarkerCard
                key={i}
                target={target}
                stat={target && shownStat(target.marker)}
                dealKinds={dealKinds}
                onLeave={target != null && target === hoveredCard ? leave : undefined}
                onMarkersMove={onMarkersMove}
              />
            )
          })}
        </>
      )}
      <MapControls getMap={() => mapRef.current} />
      <div className="map-sources">
        <DataSourcesButton />
      </div>
      <DataSources />
      <div className="top">
        <SearchBox housingTypes={housingTypes} getCenter={mapCenter} onPickRegion={goRegion} onPickBuilding={select} />
        <MapFilters
          filter={filter}
          onChange={(next) => {
            // 열어 둔 건물이 고른 주거 형태에서 빠질 수 있어 닫는다
            if (next.housingTypes !== housingTypes) select(null)
            setFilter(next)
          }}
        />
      </div>
      {selectedId != null && (
        <BuildingPanel key={dealKinds[0]} buildingId={selectedId} dealKinds={dealKinds} area={selectedArea} onAreaChange={(area) => select(selectedId, area)} onClose={() => select(null)} />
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
