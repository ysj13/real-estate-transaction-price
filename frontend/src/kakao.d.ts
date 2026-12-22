/**
 * 카카오맵 JavaScript SDK 중 이 프로젝트가 쓰는 부분만 적은 타입 선언.
 * SDK 는 스크립트로 불러와 전역 kakao 로 쓴다 (kakaoLoader.ts).
 */
declare namespace kakao.maps {
  function load(callback: () => void): void

  class LatLng {
    constructor(lat: number, lng: number)
    getLat(): number
    getLng(): number
  }
  class LatLngBounds {
    constructor()
    extend(latlng: LatLng): void
    getSouthWest(): LatLng
    getNorthEast(): LatLng
  }
  class Point {
    constructor(x: number, y: number)
    x: number
    y: number
  }
  interface MapProjection {
    containerPointFromCoords(latlng: LatLng): Point
    coordsFromContainerPoint(point: Point): LatLng
  }
  class Map {
    constructor(container: HTMLElement, options: { center: LatLng; level: number; minLevel?: number; maxLevel?: number })
    getLevel(): number
    setLevel(level: number, options?: { anchor?: LatLng; animate?: boolean }): void
    getCenter(): LatLng
    /** 지금 화면에 보이는 범위 */
    getBounds(): LatLngBounds
    setCenter(latlng: LatLng): void
    /** 부드럽게 옮긴다. 화면 크기보다 멀면 움직임 없이 바로 옮긴다 */
    panTo(latlng: LatLng): void
    /** 여백(px)은 위, 오른쪽, 아래, 왼쪽 순서 */
    setBounds(bounds: LatLngBounds, paddingTop?: number, paddingRight?: number, paddingBottom?: number, paddingLeft?: number): void
    getProjection(): MapProjection
    addControl(control: ZoomControl, position: number): void
    relayout(): void
  }
  class ZoomControl {}
  const ControlPosition: { BOTTOMRIGHT: number }

  /** 지도 위에 올리는 것들의 공통 부분 */
  interface Overlay {
    setMap(map: Map | null): void
  }
  class CustomOverlay implements Overlay {
    constructor(options: { position: LatLng; content: HTMLElement; zIndex?: number; clickable?: boolean; xAnchor?: number; yAnchor?: number })
    setMap(map: Map | null): void
    setZIndex(zIndex: number): void
  }
  interface ShapeStyle {
    strokeWeight?: number
    strokeColor?: string
    strokeOpacity?: number
    fillColor?: string
    fillOpacity?: number
  }
  class Polygon implements Overlay {
    /** path 가 배열의 배열이면 첫 번째가 바깥 선, 나머지는 구멍이다 */
    constructor(options: ShapeStyle & { path: LatLng[] | LatLng[][] })
    setMap(map: Map | null): void
  }
  class Circle implements Overlay {
    constructor(options: ShapeStyle & { center: LatLng; radius: number })
    setMap(map: Map | null): void
  }

  namespace event {
    function addListener(target: Map, type: 'zoom_start' | 'zoom_changed' | 'click' | 'idle', handler: () => void): void
  }
}
