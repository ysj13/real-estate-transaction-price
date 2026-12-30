/** 배치가 달라졌는지 견줄 좌표를 원점에서 이만큼(도) 떼어 둔다. 서비스 지역만큼 멀어야 원점에서 먼 조각도 제자리에서 1픽셀 넘게 어긋나지 않는다 */
const REFERENCE_DISTANCE = 1

/** 층에 놓인 조각이 붙은 좌표 */
interface Place {
  latitude: number
  longitude: number
}

/** 지도 위의 마커 조각들을 담는 층 */
export interface MarkerLayer {
  /** 조각을 그 좌표에 놓는다. 조각의 왼쪽 위가 좌표에 온다 */
  add(el: HTMLElement, place: Place): void
  /** 조각들을 뺀다 */
  remove(els: HTMLElement[]): void
  /** 지도가 움직여 조각들의 화면 자리가 바뀔 때마다, 바뀐 바로 그 화면에서 listener 를 부른다. 돌려준 함수를 부르면 그만 부른다 */
  onMove(listener: () => void): () => void
}

/**
 * 마커 조각을 모두 담는 층 하나를 지도에 올린다.
 * 이유: SDK 의 마커(naver.maps.Marker)를 단지마다 만들면 지도를 끌 때 마커를 하나하나 옮기고, 브라우저도 마커마다 층을 따로 만들어 마커가 수천 개면 지도가 몇 초씩 멈춘다.
 * 한 층에 담으면 지도를 끄는 동안에는 이 층만 옮기면 된다. 확대·축소처럼 조각 사이의 거리가 달라질 때만 조각의 자리를 다시 정한다
 */
export function createMarkerLayer(map: naver.maps.Map): MarkerLayer {
  const container = document.createElement('div')
  container.className = 'ov-layer'
  const places = new Map<HTMLElement, Place>()
  const listeners = new Set<() => void>()
  /** 층의 원점으로 삼은 좌표와, 배치가 달라졌는지 견줄 다른 좌표. 원점에서 견줄 좌표까지의 픽셀 거리가 그대로면 배치도 그대로다 */
  let origin: naver.maps.LatLng | null = null
  let reference: naver.maps.LatLng | null = null
  let span = { x: NaN, y: NaN }

  const offsetOf = (coord: naver.maps.LatLng) => map.getProjection().fromCoordToOffset(coord)
  const put = (el: HTMLElement, place: Place, from: naver.maps.Point) => {
    const at = offsetOf(new naver.maps.LatLng(place.latitude, place.longitude))
    el.style.left = `${at.x - from.x}px`
    el.style.top = `${at.y - from.y}px`
  }

  const overlay = new naver.maps.OverlayView()
  overlay.onAdd = () => overlay.getPanes().overlayImage.appendChild(container)
  overlay.onRemove = () => container.remove()
  overlay.draw = () => {
    if (!origin || !reference) return
    const from = offsetOf(origin)
    const to = offsetOf(reference)
    // 픽셀에 맞춰 옮긴다. 소수로 옮기면 글자가 흐려진다
    container.style.transform = `translate(${Math.round(from.x)}px, ${Math.round(from.y)}px)`
    const next = { x: to.x - from.x, y: to.y - from.y }
    const sameLayout = Math.abs(next.x - span.x) < 0.5 && Math.abs(next.y - span.y) < 0.5
    if (!sameLayout) {
      span = next
      places.forEach((place, el) => put(el, place, from))
    }
    listeners.forEach((listener) => listener())
  }
  overlay.setMap(map)

  return {
    add(el, place) {
      if (!origin) {
        const { latitude, longitude } = place
        origin = new naver.maps.LatLng(latitude, longitude)
        reference = new naver.maps.LatLng(latitude + REFERENCE_DISTANCE, longitude + REFERENCE_DISTANCE)
        overlay.draw()
      }
      places.set(el, place)
      put(el, place, offsetOf(origin))
      container.appendChild(el)
    },
    remove(els) {
      els.forEach((el) => {
        places.delete(el)
        el.remove()
      })
    },
    onMove(listener) {
      listeners.add(listener)
      return () => listeners.delete(listener)
    },
  }
}
