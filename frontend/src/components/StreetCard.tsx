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
/** 누른 자리에서 이보다 멀리(px) 옮겨 놓으면 끈 것으로 본다 */
const DRAG_PX = 4

/**
 * 카드를 띄울 건물과, 카드가 가리킬 조각(단지 마커 또는 묶음 목록의 줄).
 * 조각이 묶음 목록 안에 있으면 목록 옆에 사진만 띄운다
 */
export interface StreetCardTarget {
  marker: MapMarker
  el: HTMLElement
}

interface Props {
  target: StreetCardTarget | null
  /** 마우스를 올려 뜬 카드에만 준다. 마커를 덮은 카드가 마우스를 받아 사진 위로 옮겨 가도 떠 있고, 카드에서 벗어나면 이것을 부른다 */
  onLeave?: (e: React.MouseEvent) => void
}

/** 카드 두 장이 저마다 띄우는 건물 번호. 띄우는 것이 없는 카드는 null */
export type CardBuildings = [number | null, number | null]

/**
 * 띄울 건물들(둘까지)을 카드 두 장에 나눈다. 어느 카드가 이미 띄우던 건물은 그 카드에 두고, 새로 띄울 건물은 빈 카드에 둔다.
 * 그래서 띄우는 까닭이 바뀌어도(마우스를 올린 건물을 골랐을 때) 같은 카드가 이어서 띄운다
 */
export function keepCards(before: CardBuildings, targets: (StreetCardTarget | null)[]): CardBuildings {
  const ids = targets.flatMap((target) => (target ? [target.marker.id] : []))
  const after: CardBuildings = [before[0] != null && ids.includes(before[0]) ? before[0] : null, before[1] != null && ids.includes(before[1]) ? before[1] : null]
  ids.filter((id) => !after.includes(id)).forEach((id) => (after[after[0] == null ? 0 : 1] = id))
  return after
}

/** 카드가 마커의 어느 쪽에 붙었는지: 아래로 폈는지, 카드 왼쪽 끝이 마커 가운데에서 얼마나 떨어졌는지(px) */
interface Side {
  below: boolean
  offset: number
}

/**
 * 카드를 놓을 자리와, 카드가 펴지기 시작하는 점(transformOrigin).
 * 목록의 줄: 목록 오른쪽에, 자리가 없으면 왼쪽에, 높이는 그 줄에 맞춘다.
 * 그 건물의 마커(merged): 마커를 덮어 마커 아랫변에 카드 아랫변을 맞춘다. 마커가 커져 카드가 된 것처럼 보이고 꼬리는 그대로 남는다. 위에 자리가 없으면 아래로 편다.
 * 묶음 마커: 묶음의 값을 가리지 않게 마커 위에 띄운다.
 * 마커의 어느 쪽에 붙일지는 카드가 뜰 때 한 번 정하고(side 가 null 일 때) 그 뒤로는 받은 side 를 그대로 쓴다.
 * 그래야 지도를 옮겨 마커가 화면 가장자리에 가까워져도 카드가 뒤집히거나 밀리지 않고 마커에 붙은 채로 있다
 */
function placeOf(el: HTMLElement, merged: boolean, side: Side | null): { style: React.CSSProperties; side: Side | null } {
  const anchor = el.getBoundingClientRect()
  const list = el.closest('.bundle-pop')?.getBoundingClientRect()
  if (list) {
    const right = list.right + GAP + WIDTH <= window.innerWidth - GAP
    return {
      style: {
        left: right ? list.right + GAP : list.left - WIDTH - GAP,
        top: Math.min(Math.max(GAP, anchor.top + anchor.height / 2 - PHOTO_HEIGHT / 2), window.innerHeight - PHOTO_HEIGHT - GAP),
        transformOrigin: right ? 'left center' : 'right center',
      },
      side: null,
    }
  }
  const center = anchor.left + anchor.width / 2
  const { below, offset } = side ?? { below: anchor.top < ROOM_ABOVE, offset: Math.min(Math.max(GAP, center - WIDTH / 2), window.innerWidth - WIDTH - GAP) - center }
  const gap = merged ? -anchor.height : GAP
  return {
    style: below
      ? { left: center + offset, top: anchor.bottom + gap, transformOrigin: `${-offset}px top` }
      : { left: center + offset, bottom: window.innerHeight - anchor.top + gap, transformOrigin: `${-offset}px bottom` },
    side: { below, offset },
  }
}

/**
 * 마커에 마우스를 올리면 마커가 커지며 펴지는 카드: 거리뷰 사진과 건물 이름, 동 · 세대수 · 연차, 마커에 적혀 있던 평수와 가격.
 * 묶음 목록의 줄에 올렸을 때는 목록 옆에 사진만 띄운다 (이름과 세대수는 그 줄에 이미 있다).
 * 카드는 가리키는 조각에 붙어 다닌다: 떠 있는 동안 화면을 그릴 때마다 조각의 자리를 읽어 맞추므로 지도를 옮기면 조각과 함께 옮겨 가고, 조각이 지도에서 내려가면 숨는다.
 * 거리뷰를 한 번 만들어 계속 쓰려고, 띄울 것이 없을 때도 화면에 남아 숨어 있는다
 */
export function StreetCard({ target, onLeave }: Props) {
  const cardEl = useRef<HTMLDivElement>(null)
  /** 카드의 보이는 부분. 펴지는 움직임은 여기에만 준다. 그래야 마우스를 받는 넓이(cardEl)가 처음부터 다 펴진 크기라, 펴지는 동안 마우스를 옮겨도 접히지 않는다 */
  const faceEl = useRef<HTMLDivElement>(null)
  const photoEl = useRef<HTMLDivElement>(null)
  const viewRef = useRef<ReturnType<typeof streetView> | null>(null)
  /** 떠 있는 카드가 마커의 어느 쪽에 붙었는지. 카드가 내려가면 잊는다 */
  const sideRef = useRef<{ shown: string; side: Side | null } | null>(null)
  /** 카드에서 마우스를 누른 자리 */
  const pressRef = useRef({ x: 0, y: 0 })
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

  // 마우스를 받는 카드는 커진 마커다. 그 위에서 누르거나 굴리거나 끌면 덮고 있는 마커에 그대로 넘겨 마커에서 한 것과 같게 한다
  const holds = merged && onLeave != null
  const pass = (e: React.MouseEvent) => el?.dispatchEvent(new MouseEvent(e.type, e.nativeEvent))
  const press = (e: React.MouseEvent) => {
    pressRef.current = { x: e.clientX, y: e.clientY }
    pass(e)
  }
  // 카드를 잡고 지도를 끌었다 놓은 것은 누른 것이 아니다
  const click = (e: React.MouseEvent) => {
    if (Math.hypot(e.clientX - pressRef.current.x, e.clientY - pressRef.current.y) <= DRAG_PX) pass(e)
  }
  const passWheel = (e: React.WheelEvent) => el?.dispatchEvent(new WheelEvent(e.type, e.nativeEvent))

  /** 지금 떠 있는 카드: 건물과 뜬 곳(마커 위인지 목록 옆인지). 떠 있지 않으면 null */
  const shown = hidden ? null : `${id}-${onList}`
  // 떠 있는 동안 화면을 그릴 때마다 조각의 자리를 읽어 카드를 옮긴다. 지도가 조각을 옮긴 바로 그 화면에서 카드도 옮겨지므로 조각에 붙은 채로 움직인다
  useLayoutEffect(() => {
    if (!el || shown == null) {
      sideRef.current = null
      return
    }
    let frame = 0
    const follow = () => {
      const card = cardEl.current
      if (card && el.isConnected) {
        const { style, side } = placeOf(el, merged, sideRef.current?.shown === shown ? sideRef.current.side : null)
        sideRef.current = { shown, side }
        card.style.left = `${style.left}px`
        card.style.top = style.top == null ? '' : `${style.top}px`
        card.style.bottom = style.bottom == null ? '' : `${style.bottom}px`
        faceEl.current!.style.transformOrigin = String(style.transformOrigin)
      }
      frame = requestAnimationFrame(follow)
    }
    follow()
    return () => cancelAnimationFrame(frame)
  }, [el, shown, merged])

  // 카드가 뜨거나 다른 건물로 옮겨 갈 때마다 가리키는 조각에서부터 커지며 펴진다.
  // 화면에 나오기 전에 움직임을 건다. 나온 뒤에 걸면 다 펴진 카드가 먼저 비쳐 두 번 펴지는 것처럼 보인다
  useLayoutEffect(() => {
    if (shown == null || window.matchMedia('(prefers-reduced-motion: reduce)').matches) return
    faceEl.current?.animate(
      [
        { opacity: 0, transform: 'scale(.35)' },
        { opacity: 1, transform: 'scale(1)' },
      ],
      { duration: GROW_MS, easing: 'cubic-bezier(.2,.8,.2,1)' },
    )
  }, [shown])
  // 거리뷰가 든 칸(sv-photo)은 한 번 만든 것을 계속 쓰므로, 띄울 것이 없을 때도 같은 모양으로 그려 둔다
  return (
    <div className={`sv-card${state}${holds ? ' holds' : ''}`} ref={cardEl} hidden={hidden} onMouseLeave={onLeave} onMouseDown={press} onClick={click} onWheel={passWheel}>
      <div className="sv-face" ref={faceEl}>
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
    </div>
  )
}
