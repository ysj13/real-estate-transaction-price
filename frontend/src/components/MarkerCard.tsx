import { useQuery } from '@tanstack/react-query'
import { useLayoutEffect, useRef } from 'react'
import { fetchBuilding } from '../api/client'
import { buildingLabel } from '../format'
import { DEAL_KINDS, valueText } from '../mapUtil'
import type { DealMarker, MarkerStat } from '../mapUtil'
import type { DealKind } from '../types'

/** 카드와 그것이 가리키는 것 사이의 틈 (px) */
const GAP = 10
/** 카드 폭 (px). MapPage.css 의 .mc-card 와 같아야 한다 */
const WIDTH = 220
/** 카드가 펴지는 시간 (ms) */
const GROW_MS = 220
/** 누른 자리에서 이보다 멀리(px) 옮겨 놓으면 끈 것으로 본다 */
export const DRAG_PX = 4

/** 카드를 띄울 건물과, 카드가 가리킬 마커 조각 */
export interface MarkerCardTarget {
  marker: DealMarker
  el: HTMLElement
}

interface Props {
  target: MarkerCardTarget | null
  /** 그 건물의 마커에 적힌 평형과 값. 거래가 없는 건물이면 null */
  stat: MarkerStat | null
  /** 필터에서 고른 거래 유형들. 유형마다 한 줄을 적는다 */
  dealKinds: DealKind[]
  /** 마우스를 올려 뜬 카드에만 준다. 그 카드는 마우스를 받아 카드 위로 옮겨 가도 떠 있고, 카드에서 벗어나면 이것을 부른다 */
  onLeave?: (e: React.MouseEvent) => void
}

/** 카드 두 장이 저마다 띄우는 건물 번호. 띄우는 것이 없는 카드는 null */
export type CardBuildings = [number | null, number | null]

/**
 * 띄울 건물들(둘까지)을 카드 두 장에 나눈다. 어느 카드가 이미 띄우던 건물은 그 카드에 두고, 새로 띄울 건물은 빈 카드에 둔다.
 * 그래서 띄우는 까닭이 바뀌어도(마우스를 올린 건물을 골랐을 때) 같은 카드가 이어서 띄운다
 */
export function keepCards(before: CardBuildings, targets: (MarkerCardTarget | null)[]): CardBuildings {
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
 * 카드를 놓을 자리와, 카드가 펴지기 시작하는 점(transformOrigin). height 는 카드의 높이다.
 * 마커를 덮어 마커 아랫변에 카드 아랫변을 맞춘다. 마커가 커져 카드가 된 것처럼 보이고 꼬리는 그대로 남는다. 위에 자리가 없으면 아래로 편다.
 * 마커의 어느 쪽에 붙일지는 카드가 뜰 때 한 번 정하고(side 가 null 일 때) 그 뒤로는 받은 side 를 그대로 쓴다.
 * 그래야 지도를 옮겨 마커가 화면 가장자리에 가까워져도 카드가 뒤집히거나 밀리지 않고 마커에 붙은 채로 있다
 */
function placeOf(el: HTMLElement, height: number, side: Side | null): { style: React.CSSProperties; side: Side } {
  const anchor = el.getBoundingClientRect()
  const center = anchor.left + anchor.width / 2
  const gap = -anchor.height
  const { below, offset } = side ?? { below: anchor.top - gap < height + GAP, offset: Math.min(Math.max(GAP, center - WIDTH / 2), window.innerWidth - WIDTH - GAP) - center }
  return {
    style: below
      ? { left: center + offset, top: anchor.bottom + gap, transformOrigin: `${-offset}px top` }
      : { left: center + offset, bottom: window.innerHeight - anchor.top + gap, transformOrigin: `${-offset}px bottom` },
    side: { below, offset },
  }
}

/**
 * 마커에 마우스를 올리면 마커가 커지며 펴지는 요약 카드: 건물 이름, 동 · 세대수 · 연차 · 평수, 그리고 필터에서 고른 거래 유형마다 한 줄.
 * 값은 마커에 적힌 그 평형의 것이고, 그 평형에 거래가 없는 유형은 "거래 없음"이다. 매매·전세는 마지막으로 거래된 달의 평균, 월세는 가장 최근 계약 한 건이다.
 * 카드는 가리키는 조각에 붙어 다닌다: 떠 있는 동안 화면을 그릴 때마다 조각의 자리를 읽어 맞추므로 지도를 옮기면 조각과 함께 옮겨 가고, 조각이 지도에서 내려가면 숨는다
 */
export function MarkerCard({ target, stat, dealKinds, onLeave }: Props) {
  const cardEl = useRef<HTMLDivElement>(null)
  /** 카드의 보이는 부분. 펴지는 움직임은 여기에만 준다. 그래야 마우스를 받는 넓이(cardEl)가 처음부터 다 펴진 크기라, 펴지는 동안 마우스를 옮겨도 접히지 않는다 */
  const faceEl = useRef<HTMLDivElement>(null)
  /** 떠 있는 카드가 마커의 어느 쪽에 붙었는지. 카드가 내려가면 잊는다 */
  const sideRef = useRef<{ shown: number; side: Side } | null>(null)
  /** 카드에서 마우스를 누른 자리 */
  const pressRef = useRef({ x: 0, y: 0 })

  const marker = target?.marker
  // 준공 연도는 마커 응답에 없어서 건물 정보를 따로 받는다 (왼쪽 패널과 같은 조회라 한 번 받은 것은 다시 받지 않는다)
  const detail = useQuery({ queryKey: ['building', marker?.id], queryFn: () => fetchBuilding(marker!.id), enabled: marker != null }).data

  // 둘째 줄은 동 · 세대수 · 연차 · 평수. 이름이 없는 건물은 이름 자리에 이미 주소를 적으므로 동을 뺀다. 연차는 패널과 같게 준공한 해를 1년차로 센다
  const approvedYear = marker && detail?.id === marker.id && detail.approvedDate ? Number(detail.approvedDate.slice(0, 4)) : null
  const facts = marker
    ? [
        marker.name ? marker.legalDongName : null,
        marker.householdCount == null ? null : `${marker.householdCount.toLocaleString('ko-KR')}세대`,
        approvedYear == null ? null : `${new Date().getFullYear() - approvedYear + 1}년차`,
        stat ? `${stat.py}평` : null,
      ].filter(Boolean)
    : []

  // 가리키던 조각이 지도에서 내려갔으면 띄우지 않는다
  const el = target?.el.isConnected ? target.el : null

  // 마우스를 올려 뜬 카드는 커진 마커다. 그 위에서 누르거나 굴리거나 끌면 덮고 있는 마커에 그대로 넘겨 마커에서 한 것과 같게 한다
  const holds = el != null && onLeave != null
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

  /** 지금 떠 있는 카드의 건물. 떠 있지 않으면 null */
  const shown = el && marker ? marker.id : null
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
        const { style, side } = placeOf(el, card.offsetHeight, sideRef.current?.shown === shown ? sideRef.current.side : null)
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
  }, [el, shown])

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

  return (
    <div className={`mc-card${holds ? ' holds' : ''}`} ref={cardEl} hidden={!el} onMouseLeave={onLeave} onMouseDown={press} onClick={click} onWheel={passWheel}>
      <div className="mc-face" ref={faceEl}>
        {marker && (
          <>
            <b>{buildingLabel(marker)}</b>
            <span>{facts.join(' · ')}</span>
            <div className="mc-rows">
              {DEAL_KINDS.filter((d) => dealKinds.includes(d.kind)).map(({ kind, label }) => {
                const value = stat?.values[kind]
                return (
                  <div key={kind}>
                    <span>
                      {label}
                      {kind === 'MONTHLY_RENT' && value && <i>최근 계약</i>}
                    </span>
                    {value ? <b>{valueText(value)}</b> : <b className="none">거래 없음</b>}
                  </div>
                )
              })}
            </div>
          </>
        )}
      </div>
    </div>
  )
}
