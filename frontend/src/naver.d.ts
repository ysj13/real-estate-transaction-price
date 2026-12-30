/**
 * 네이버 지도 JavaScript API v3 중 이 프로젝트가 쓰는 부분만 적은 타입 선언.
 * SDK 는 스크립트로 불러와 전역 naver 로 쓴다 (naverLoader.ts).
 */
declare namespace naver.maps {
  class LatLng {
    constructor(lat: number, lng: number)
    lat(): number
    lng(): number
  }
  class LatLngBounds {
    constructor(sw: LatLng, ne: LatLng)
    getSW(): LatLng
    getNE(): LatLng
  }
  class Point {
    constructor(x: number, y: number)
    x: number
    y: number
  }
  interface MapProjection {
    /** 좌표 → 지도 위의 픽셀 위치 */
    fromCoordToOffset(coord: LatLng): Point
    fromOffsetToCoord(offset: Point): LatLng
  }

  class Map {
    constructor(
      container: HTMLElement,
      options: {
        center: LatLng
        zoom: number
        maxZoom?: number
        /** 화면이 이 범위 밖으로 나가지 않는다. 범위가 화면을 채우는 배율보다 더 축소되지도 않는다 */
        maxBounds?: LatLngBounds
        /** GL(벡터) 방식으로 그린다. 맞춤 스타일은 이 방식에서만 된다 */
        gl?: boolean
        /** Map Style Editor 에서 발행한 스타일 ID */
        customStyleId?: string
      },
    )
    /** 배율. 숫자가 클수록 확대다. GL 방식에서는 소수로도 나온다 */
    getZoom(): number
    /** 지도 중심 */
    getCenter(): LatLng
    /** effect 를 켜면 배율이 부드럽게 바뀐다 */
    setZoom(zoom: number, effect?: boolean): void
    /** 지금 화면에 보이는 범위 */
    getBounds(): LatLngBounds
    setCenter(latlng: LatLng): void
    /** 화면을 픽셀만큼 옮긴다. y 가 양수면 지도 위의 것들이 위로 올라간다 */
    panBy(offset: Point): void
    /** 부드럽게 옮긴다 */
    panTo(latlng: LatLng): void
    /** 위치와 배율을 함께 부드럽게 바꾼다. duration 은 걸리는 시간(ms) */
    morph(latlng: LatLng, zoom: number, options?: { duration?: number }): void
    getProjection(): MapProjection
    destroy(): void
  }

  /** 지도 위에 올리는 것들의 공통 부분 */
  interface Overlay {
    setMap(map: Map | null): void
  }
  /** 직접 그리는 오버레이. 아래 세 함수를 채워 쓴다: 지도에 올릴 때 onAdd, 내릴 때 onRemove, 지도가 움직이거나 배율이 바뀔 때마다 draw 가 불린다 */
  class OverlayView implements Overlay {
    setMap(map: Map | null): void
    /** 지도 위의 층들. overlayImage 가 마커가 놓이는 층이다 */
    getPanes(): { overlayImage: HTMLElement }
    onAdd: () => void
    onRemove: () => void
    draw: () => void
  }
  interface ShapeStyle {
    strokeWeight?: number
    strokeColor?: string
    strokeOpacity?: number
    fillColor?: string
    fillOpacity?: number
  }
  class Polygon implements Overlay {
    /** paths 의 첫 번째가 바깥 선, 나머지는 구멍이다 */
    constructor(options: ShapeStyle & { paths: LatLng[][] })
    setMap(map: Map | null): void
  }
  class Circle implements Overlay {
    constructor(options: ShapeStyle & { center: LatLng; radius: number })
    setMap(map: Map | null): void
  }

  /** 시선: pan 은 북쪽이 0도인 방위(시계 방향), tilt 는 올려다보는 각도, fov 는 화각 */
  interface PanoramaPov {
    pan: number
    tilt: number
    fov: number
  }
  /** 거리뷰. panorama 모듈을 불러와야 쓸 수 있다 */
  class Panorama {
    /** position 에서 가장 가까운 장면을 띄운다 */
    constructor(container: HTMLElement, options: { size?: { width: number; height: number }; position: LatLng; pov: PanoramaPov; flightSpot?: boolean; aroundControl?: boolean; zoomControl?: boolean })
    setPosition(position: LatLng): void
    setPov(pov: PanoramaPov): void
    /** 지금 장면. coord 는 찍은 자리(x 경도, y 위도), photodate 는 촬영 일시 (YYYY-MM-DD ...) */
    getLocation(): { coord: { x: number; y: number }; photodate: string }
  }

  namespace Event {
    /** 돌려주는 값은 removeListener 에 넘겨 듣기를 그만둘 때 쓴다. init 은 지도가 첫 화면을 그릴 준비를 마쳤을 때 한 번 온다 */
    function addListener(target: Map, type: 'click' | 'tap' | 'bounds_changed' | 'init', handler: () => void): object
    /** 장면을 띄우려 할 때마다 온다. status 가 'OK' 가 아니면 그 자리에 거리뷰가 없다 */
    function addListener(target: Panorama, type: 'pano_status', handler: (status: string) => void): object
    function removeListener(listener: object): void
  }
}
