import { useQuery } from '@tanstack/react-query'
import { useEffect, useLayoutEffect, useRef, useState } from 'react'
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
const WIDTH = 220
const PHOTO_HEIGHT = 124
/** 마커 위에 이만큼(px) 자리가 없으면 카드를 마커 아래로 편다 */
const ROOM_ABOVE = 230
/** 카드가 펴지는 시간 (ms) */
const GROW_MS = 220

/**
 * 카드를 띄울 건물과, 카드가 가리킬 조각(단지 마커 또는 묶음 목록의 줄).
 * 조각이 묶음 목록 안에 있으면 목록 옆에 사진만 띄운다
 */
export interface StreetCardTarget {
  marker: MapMarker
  el: HTMLElement
}

/**
 * 카드를 놓을 자리와, 카드가 펴지기 시작하는 점(transformOrigin).
 * 목록의 줄: 목록 오른쪽에, 자리가 없으면 왼쪽에, 높이는 그 줄에 맞춘다.
 * 그 건물의 마커(merged): 마커를 덮어 마커 아랫변에 카드 아랫변을 맞춘다. 마커가 커져 카드가 된 것처럼 보이고 꼬리는 그대로 남는다. 위에 자리가 없으면 아래로 편다.
 * 묶음 마커: 묶음의 값을 가리지 않게 마커 위에 띄운다
 */
function placeOf(el: HTMLElement, merged: boolean): React.CSSProperties {
  const anchor = el.getBoundingClientRect()
  const list = el.closest('.bundle-pop')?.getBoundingClientRect()
  if (list) {
    const right = list.right + GAP + WIDTH <= window.innerWidth - GAP
    return {
      left: right ? list.right + GAP : list.left - WIDTH - GAP,
      top: Math.min(Math.max(GAP, anchor.top + anchor.height / 2 - PHOTO_HEIGHT / 2), window.innerHeight - PHOTO_HEIGHT - GAP),
      transformOrigin: right ? 'left center' : 'right center',
    }
  }
  const center = anchor.left + anchor.width / 2
  const left = Math.min(Math.max(GAP, center - WIDTH / 2), window.innerWidth - WIDTH - GAP)
  const gap = merged ? -anchor.height : GAP
  return anchor.top < ROOM_ABOVE
    ? { left, top: anchor.bottom + gap, transformOrigin: `${center - left}px top` }
    : { left, bottom: window.innerHeight - anchor.top + gap, transformOrigin: `${center - left}px bottom` }
}

/**
 * 마커에 마우스를 올리면 마커가 커지며 펴지는 카드: 거리뷰 사진과 건물 이름, 동 · 세대수 · 연차, 마커에 적혀 있던 평수와 가격.
 * 묶음 목록의 줄에 올렸을 때는 목록 옆에 사진만 띄운다 (이름과 세대수는 그 줄에 이미 있다).
 * 카드는 가리키는 조각 위에 뜨고, 사용자가 지도를 움직이기 시작하면 화면의 그 자리에 멈춘다 (조각은 지도와 함께 옮겨 가고 카드는 남는다). 조각이 지도에서 내려가면 숨는다.
 * 거리뷰를 한 번 만들어 계속 쓰려고, 띄울 것이 없을 때도 화면에 남아 숨어 있는다
 */
export function StreetCard({ target }: { target: StreetCardTarget | null }) {
  const cardEl = useRef<HTMLDivElement>(null)
  const photoEl = useRef<HTMLDivElement>(null)
  const viewRef = useRef<ReturnType<typeof streetView> | null>(null)
  /** 자리를 멈춘 카드의 건물 번호. 멈추지 않았으면 null */
  const stoppedFor = useRef<number | null>(null)
  /** 지금 카드가 떠 있는 건물 번호. 떠 있지 않으면 null */
  const shownId = useRef<number | null>(null)
  /** 장면을 다 찾은 건물과 그 결과. scene 이 null 이면 거리뷰가 없는 곳이다 */
  const [found, setFound] = useState<{ id: number; scene: Scene | null } | null>(null)

  // 마커 목록을 다시 받으면 같은 건물도 새 객체로 오므로, 건물이 바뀌었는지는 번호와 좌표로 본다
  const marker = target?.marker
  const id = marker?.id
  const latitude = marker?.latitude
  const longitude = marker?.longitude
  useEffect(() => {
    if (id == null || latitude == null || longitude == null) return
    let alive = true
    let reveal = 0
    viewRef.current ??= streetView(photoEl.current!)
    viewRef.current.show(latitude, longitude).then((scene) => {
      if (!alive) return
      if (!scene) setFound({ id, scene })
      else reveal = window.setTimeout(() => setFound({ id, scene }), REVEAL_DELAY)
    })
    return () => {
      alive = false
      window.clearTimeout(reveal)
    }
  }, [id, latitude, longitude])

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

  // 가리키던 조각이 지도에서 내려갔으면 띄우지 않는다
  const el = target?.el.isConnected ? target.el : null
  const onList = el?.closest('.bundle-pop') != null
  // 목록 옆에는 사진만 띄우므로 거리뷰가 없으면 띄울 것이 없다
  const hidden = !el || (onList && scene === null)
  const state = scene === undefined ? ' loading' : scene === null ? ' nophoto' : ''
  // 그 건물만의 마커를 가리키면 카드가 마커를 덮으므로, 마커에 적힌 평수와 가격을 카드 맨 아래에 그대로 옮겨 적는다
  const merged = el != null && !onList && el.dataset.building === String(marker?.id)
  const price = merged ? { area: el.querySelector('span')?.textContent, amount: el.querySelector('b')?.textContent } : null

  /** 지금 떠 있는 카드: 건물과 뜬 곳(마커 위인지 목록 옆인지). 떠 있지 않으면 null */
  const shown = hidden ? null : `${id}-${onList}`
  // 카드가 뜨면 조각 위에 자리를 잡고, 단지를 열며 지도가 스스로 옮겨 가는 동안에는 조각을 따라간다.
  // 사용자가 지도를 움직이기 시작하면(아래의 입력) 그 자리에 멈춘다. 지도를 끄는 동안 마커가 다시 그려져 조각이 바뀌어도 멈춘 채로 둔다
  useLayoutEffect(() => {
    shownId.current = shown == null ? null : (id ?? null)
    if (!el || shown == null || id == null) return
    let frame = 0
    const follow = () => {
      if (stoppedFor.current === id) return
      const card = cardEl.current
      if (card && el.isConnected) {
        const place = placeOf(el, merged)
        card.style.left = `${place.left}px`
        card.style.top = place.top == null ? '' : `${place.top}px`
        card.style.bottom = place.bottom == null ? '' : `${place.bottom}px`
        card.style.transformOrigin = String(place.transformOrigin)
      }
      frame = requestAnimationFrame(follow)
    }
    follow()
    return () => cancelAnimationFrame(frame)
  }, [el, shown, id, merged])
  // 누르기·키 입력: 카드가 떠 있으면 그 카드를 멈추고, 떠 있지 않으면 멈춤을 푼다 (같은 건물의 카드를 새로 띄우면 다시 마커 위에 뜬다).
  // 휠은 멈추기만 한다. 확대·축소하는 동안 마커가 다시 그려지며 카드가 잠깐 내려가도 멈춤이 풀리지 않게 한다
  useEffect(() => {
    const press = () => (stoppedFor.current = shownId.current)
    const wheel = () => (stoppedFor.current = shownId.current ?? stoppedFor.current)
    window.addEventListener('pointerdown', press, true)
    window.addEventListener('keydown', press, true)
    window.addEventListener('wheel', wheel, { capture: true, passive: true })
    return () => {
      window.removeEventListener('pointerdown', press, true)
      window.removeEventListener('keydown', press, true)
      window.removeEventListener('wheel', wheel, true)
    }
  }, [])

  // 카드가 뜨거나 다른 건물로 옮겨 갈 때마다 가리키는 조각에서부터 커지며 펴진다
  useEffect(() => {
    if (shown == null || window.matchMedia('(prefers-reduced-motion: reduce)').matches) return
    cardEl.current?.animate(
      [
        { opacity: 0, transform: 'scale(.35)' },
        { opacity: 1, transform: 'scale(1)' },
      ],
      { duration: GROW_MS, easing: 'cubic-bezier(.2,.8,.2,1)' },
    )
  }, [shown])
  // 거리뷰가 든 칸(sv-photo)은 한 번 만든 것을 계속 쓰므로, 띄울 것이 없을 때도 같은 모양으로 그려 둔다
  return (
    <div className={`sv-card${state}`} ref={cardEl} hidden={hidden}>
      <div className="sv-photo-box">
        <div className="sv-photo" ref={photoEl} />
        {scene && <div className="sv-date">{scene.date}</div>}
      </div>
      {marker && !onList && (
        <div className="sv-body">
          <b>{buildingLabel(marker)}</b>
          <span>{facts.join(' · ')}</span>
          {price && (
            <div className="sv-price">
              {price.area && <small>{price.area}</small>}
              <em>{price.amount}</em>
            </div>
          )}
        </div>
      )}
    </div>
  )
}
