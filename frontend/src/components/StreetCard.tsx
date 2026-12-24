import { useQuery } from '@tanstack/react-query'
import { useEffect, useRef, useState } from 'react'
import { fetchBuilding } from '../api/client'
import { buildingLabel } from '../format'
import { streetView } from '../streetView'
import type { Scene } from '../streetView'
import type { MapMarker } from '../types'

/** 새 장면의 그림이 채워지기를 기다리는 시간 (ms). 그동안은 사진 칸에 뼈대를 보여 준다 */
const REVEAL_DELAY = 450
/** 카드와 그것이 가리키는 것 사이의 틈 (px) */
const GAP = 10
/** 카드 폭과 사진 높이 (px). MapPage.css 의 .sv-card 와 같아야 한다 */
const WIDTH = 300
const PHOTO_HEIGHT = 180
/** 마커 위에 이만큼(px) 자리가 없으면 카드를 마커 아래에 띄운다 */
const ROOM_ABOVE = 260

/**
 * 카드를 띄울 건물과 자리.
 * anchor 는 마우스를 올린 것(마커 또는 목록의 줄)의 화면 위치. list 가 있으면 묶음 목록의 줄에 올린 것이고 그 목록의 화면 위치다
 */
export interface StreetCardTarget {
  marker: MapMarker
  anchor: DOMRect
  list: DOMRect | null
}

/** 카드를 놓을 자리. 목록의 줄: 목록 오른쪽에, 자리가 없으면 왼쪽에, 높이는 그 줄에 맞춘다. 마커: 마커 위에, 자리가 없으면 아래에 */
function placeOf({ anchor, list }: StreetCardTarget): React.CSSProperties {
  if (list) {
    return {
      left: list.right + GAP + WIDTH > window.innerWidth - GAP ? list.left - WIDTH - GAP : list.right + GAP,
      top: Math.min(Math.max(GAP, anchor.top + anchor.height / 2 - PHOTO_HEIGHT / 2), window.innerHeight - PHOTO_HEIGHT - GAP),
    }
  }
  const left = Math.min(Math.max(GAP, anchor.left + anchor.width / 2 - WIDTH / 2), window.innerWidth - WIDTH - GAP)
  return anchor.top < ROOM_ABOVE ? { left, top: anchor.bottom + GAP } : { left, bottom: window.innerHeight - anchor.top + GAP }
}

/**
 * 마커에 마우스를 올리면 뜨는 카드: 거리뷰 사진과 건물 이름, 동 · 세대수 · 연차.
 * 묶음 목록의 줄에 올렸을 때는 목록 옆에 사진만 띄운다 (이름과 세대수는 그 줄에 이미 있다).
 * 거리뷰를 한 번 만들어 계속 쓰려고, 띄울 것이 없을 때도 화면에 남아 숨어 있는다
 */
export function StreetCard({ target }: { target: StreetCardTarget | null }) {
  const photoEl = useRef<HTMLDivElement>(null)
  const viewRef = useRef<ReturnType<typeof streetView> | null>(null)
  /** 장면을 다 찾은 건물과 그 결과. scene 이 null 이면 거리뷰가 없는 곳이다 */
  const [found, setFound] = useState<{ id: number; scene: Scene | null } | null>(null)

  const marker = target?.marker
  useEffect(() => {
    if (!marker) return
    let alive = true
    let reveal = 0
    viewRef.current ??= streetView(photoEl.current!)
    viewRef.current.show(marker.latitude, marker.longitude).then((scene) => {
      if (!alive) return
      if (!scene) setFound({ id: marker.id, scene })
      else reveal = window.setTimeout(() => setFound({ id: marker.id, scene }), REVEAL_DELAY)
    })
    return () => {
      alive = false
      window.clearTimeout(reveal)
    }
  }, [marker])

  // 준공 연도는 마커 응답에 없어서 건물 정보를 따로 받는다 (왼쪽 패널과 같은 조회라 한 번 받은 것은 다시 받지 않는다)
  const detail = useQuery({ queryKey: ['building', marker?.id], queryFn: () => fetchBuilding(marker!.id), enabled: marker != null }).data

  const scene = marker && found?.id === marker.id ? found.scene : undefined

  // 둘째 줄은 동 · 세대수 · 연차. 이름이 없는 건물은 이름 자리에 이미 주소를 적으므로 동을 뺀다. 연차는 패널과 같게 준공한 해를 1년차로 센다
  const approvedYear = marker && detail?.id === marker.id && detail.approvedDate ? Number(detail.approvedDate.slice(0, 4)) : null
  const facts = marker
    ? [
        marker.name ? marker.legalDongName : null,
        marker.householdCount == null ? null : `${marker.householdCount.toLocaleString('ko-KR')}세대`,
        approvedYear == null ? null : `${new Date().getFullYear() - approvedYear + 1}년차`,
      ].filter(Boolean)
    : []

  const onList = target?.list != null
  // 목록 옆에는 사진만 띄우므로 거리뷰가 없으면 띄울 것이 없다
  const hidden = !target || (onList && scene === null)
  const state = scene === undefined ? ' loading' : scene === null ? ' nophoto' : ''
  // 거리뷰가 든 칸(sv-photo)은 한 번 만든 것을 계속 쓰므로, 띄울 것이 없을 때도 같은 모양으로 그려 둔다
  return (
    <div className={`sv-card${state}`} style={target ? placeOf(target) : undefined} hidden={hidden}>
      <div className="sv-photo-box">
        <div className="sv-photo" ref={photoEl} />
        {scene && <div className="sv-date">{scene.date}</div>}
      </div>
      {marker && !onList && (
        <div className="sv-body">
          <b>{buildingLabel(marker)}</b>
          <span>{facts.join(' · ')}</span>
        </div>
      )}
    </div>
  )
}
