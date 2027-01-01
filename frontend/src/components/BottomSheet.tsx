import { useLayoutEffect, useRef, useState } from 'react'
import type { ReactNode } from 'react'
import { createPortal } from 'react-dom'

/** 이만큼(px) 넘게 끌어 내리면 닫는다 */
const CLOSE_DISTANCE = 80
/** 빠르게 쓸어내린 것으로 보는 기준: 이 거리(px)를 넘고 이 속도(px/ms)보다 빠를 때 */
const FLICK_DISTANCE = 30
const FLICK_SPEED = 0.5
/** 내려가는 데 걸리는 시간 (ms). MapPage.css 의 .sheet 전환 시간과 같아야 한다 */
const LEAVE_MS = 280

interface Props {
  onClose: () => void
  /** 뒤를 어둡게 덮는다. 덮은 곳을 누르면 닫힌다. 덮지 않으면 뒤의 지도를 그대로 만질 수 있다 */
  dim?: boolean
  children: ReactNode
}

/**
 * 폰 화면 아래에서 올라오는 시트. 내용 높이만큼만 올라오고, 내용이 길면 화면의 70% 에서 멈추고 안에서 스크롤한다.
 * 어디를 잡든 끌어 내려 닫을 수 있다. 안에서 스크롤하는 중에는 맨 위에 있을 때만 끌어 내려진다
 */
export function BottomSheet({ onClose, dim = false, children }: Props) {
  const sheetRef = useRef<HTMLDivElement>(null)
  const bodyRef = useRef<HTMLDivElement>(null)
  const drag = useRef<{ from: number; at: number; on: boolean } | null>(null)
  /** 끌다 놓은 직후인가. 끌다 놓은 것은 누른 것이 아니므로 그 누름은 버린다 */
  const dragged = useRef(false)
  const [leaving, setLeaving] = useState(false)

  // 안에서 스크롤할 것이 있을 때만 세로 끌기를 브라우저에 맡긴다. 아니면 끌기는 모두 시트를 움직인다
  useLayoutEffect(() => {
    const body = bodyRef.current!
    body.style.touchAction = body.scrollHeight > body.clientHeight ? 'pan-y' : 'none'
  })

  /** 아래로 내려 보낸 뒤 닫는다 */
  const leave = () => {
    setLeaving(true)
    window.setTimeout(onClose, LEAVE_MS)
  }

  const onPointerDown = (e: React.PointerEvent) => {
    dragged.current = false
    // 막대의 손잡이를 끄는 것은 시트를 끄는 것이 아니다
    if ((e.target as HTMLElement).closest('input[type="range"]')) return
    drag.current = { from: e.clientY, at: e.timeStamp, on: false }
  }
  const onPointerMove = (e: React.PointerEvent) => {
    const sheet = sheetRef.current!
    if (!drag.current) return
    const y = e.clientY - drag.current.from
    if (!drag.current.on) {
      if (Math.abs(y) < 8) return // 손가락은 누르기만 해도 조금 떨린다
      const onGrip = (e.target as HTMLElement).closest('.sheet-grip') != null
      if (y < 0 || (!onGrip && bodyRef.current!.scrollTop > 0)) {
        drag.current = null
        return
      }
      drag.current.on = true
      sheet.setPointerCapture(e.pointerId)
      sheet.classList.add('dragging')
    }
    sheet.style.transform = `translateY(${Math.max(0, y)}px)`
  }
  const onPointerEnd = (e: React.PointerEvent) => {
    const sheet = sheetRef.current!
    if (!drag.current) return
    const { from, at, on } = drag.current
    drag.current = null
    if (!on) return
    dragged.current = true
    sheet.classList.remove('dragging')
    sheet.style.transform = ''
    const y = e.clientY - from
    if (y > CLOSE_DISTANCE || (y > FLICK_DISTANCE && y / (e.timeStamp - at) > FLICK_SPEED)) leave()
  }

  // 시험 중 (useMapUnderClock.ts 의 sheet-test): 시트와 어두운 막을 지도 칸 바로 아래에 놓는다. 그래야 막을 화면에 고정하지 않고도 화면 전체를 덮을 수 있다 (MapPage.css 의 html.sheet-test)
  const host = document.documentElement.classList.contains('sheet-test') ? document.querySelector('.map-screen') : null

  const sheet = (
    <>
      {dim && <div className={`sheet-dim${leaving ? ' leaving' : ''}`} onClick={leave} />}
      <div
        className={`sheet${leaving ? ' leaving' : ''}`}
        ref={sheetRef}
        onPointerDown={onPointerDown}
        onPointerMove={onPointerMove}
        onPointerUp={onPointerEnd}
        onPointerCancel={onPointerEnd}
        onClickCapture={(e) => {
          if (!dragged.current) return
          dragged.current = false
          e.stopPropagation()
          e.preventDefault()
        }}
      >
        <div className="sheet-grip" />
        <button className="close sheet-close" aria-label="닫기" onClick={leave}>
          <svg width="12" height="12" viewBox="0 0 12 12" aria-hidden="true">
            <path d="M1.5 1.5l9 9M10.5 1.5l-9 9" stroke="currentColor" strokeWidth="1.6" strokeLinecap="round" />
          </svg>
        </button>
        <div className="sheet-body" ref={bodyRef}>
          {children}
        </div>
      </div>
    </>
  )
  return host ? createPortal(sheet, host) : sheet
}
