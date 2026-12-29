import { useEffect, useState } from 'react'
import { isInServiceArea } from '../serviceArea'

interface Props {
  /** 지도. 아직 만들어지지 않았으면 null */
  getMap: () => naver.maps.Map | null
}

/** 내 위치로 갈 때 맞추는 배율. 이보다 멀리 보고 있었으면 동네가 보일 만큼 당긴다 */
const LOCATE_ZOOM = 16
const MESSAGE_MS = 3000

/** 지도 오른쪽 아래의 단추들: 확대, 축소, 내 위치로 가기 */
export function MapControls({ getMap }: Props) {
  const [locating, setLocating] = useState(false)
  /** 내 위치로 갈 수 없을 때 잠깐 보여 주는 말 */
  const [message, setMessage] = useState('')
  useEffect(() => {
    if (!message) return
    const timer = setTimeout(() => setMessage(''), MESSAGE_MS)
    return () => clearTimeout(timer)
  }, [message])

  const zoomBy = (step: number) => {
    const map = getMap()
    map?.setZoom(map.getZoom() + step, true)
  }

  const locate = () => {
    if (!navigator.geolocation) return setMessage('이 브라우저에서는 위치를 알 수 없습니다')
    setLocating(true)
    navigator.geolocation.getCurrentPosition(
      ({ coords }) => {
        setLocating(false)
        const map = getMap()
        if (!map) return
        if (!isInServiceArea(coords.latitude, coords.longitude)) return setMessage('지금은 수도권만 볼 수 있습니다')
        if (map.getZoom() < LOCATE_ZOOM) map.setZoom(LOCATE_ZOOM)
        map.setCenter(new naver.maps.LatLng(coords.latitude, coords.longitude))
      },
      (error) => {
        setLocating(false)
        setMessage(error.code === error.PERMISSION_DENIED ? '위치 권한을 허용해 주세요' : '위치를 알 수 없습니다')
      },
      { timeout: 10_000, maximumAge: 60_000 },
    )
  }

  return (
    <div className="map-ctl">
      <div className="ctl-zoom">
        <button aria-label="확대" onClick={() => zoomBy(1)}>
          <svg width="16" height="16" viewBox="0 0 16 16" stroke="currentColor" strokeWidth="1.6" strokeLinecap="round" aria-hidden="true">
            <path d="M8 2.5v11M2.5 8h11" />
          </svg>
        </button>
        <button aria-label="축소" onClick={() => zoomBy(-1)}>
          <svg width="16" height="16" viewBox="0 0 16 16" stroke="currentColor" strokeWidth="1.6" strokeLinecap="round" aria-hidden="true">
            <path d="M2.5 8h11" />
          </svg>
        </button>
      </div>
      <button className={`ctl-locate${locating ? ' busy' : ''}`} aria-label="내 위치로 가기" disabled={locating} onClick={locate}>
        <svg width="20" height="20" viewBox="0 0 20 20" fill="none" stroke="currentColor" strokeWidth="1.6" strokeLinecap="round" aria-hidden="true">
          <circle cx="10" cy="10" r="6" />
          <path d="M10 1.5v3M10 15.5v3M1.5 10h3M15.5 10h3" />
          <circle cx="10" cy="10" r="1.2" fill="currentColor" stroke="none" />
        </svg>
      </button>
      {message && <div className="ctl-message">{message}</div>}
    </div>
  )
}
