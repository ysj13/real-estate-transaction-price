import { useEffect, useRef, useState } from 'react'
import type { ReactNode } from 'react'
import { loadNaverMaps } from '../naverLoader'
import { streetView } from '../streetView'
import type { Scene } from '../streetView'

/** 새 장면의 그림이 채워지기를 기다리는 시간 (ms). 그동안은 사진 칸에 뼈대를 보여 준다 */
const REVEAL_DELAY = 450

/**
 * 단지 패널 맨 위의 거리뷰 사진. 건물 좌표에서 가장 가까운 장면을 건물 쪽으로 돌려 패널 폭에 꽉 채우고, 받은 머리글(children)을 그 위에 얹는다.
 * 장면을 찾는 동안에는 뼈대를 보여 주고, 거리뷰가 없는 곳이면 사진 칸을 접어 머리글만 남긴다.
 * 패널을 굴리는 데 걸리지 않게 사진은 마우스를 받지 않는다 (돌리거나 확대할 수 없다)
 */
export function StreetPhoto({ latitude, longitude, children }: { latitude: number; longitude: number; children: ReactNode }) {
  const photoEl = useRef<HTMLDivElement>(null)
  const viewRef = useRef<ReturnType<typeof streetView> | null>(null)
  const at = `${latitude},${longitude}`
  /** 장면을 다 찾은 자리와 그 결과. scene 이 null 이면 거리뷰가 없는 곳이다 */
  const [found, setFound] = useState<{ at: string; scene: Scene | null } | null>(null)

  useEffect(() => {
    let alive = true
    let reveal = 0
    // 단지 주소로 바로 들어오면 지도보다 패널이 먼저 뜰 수 있어 지도 SDK 를 기다린다
    loadNaverMaps()
      .then(() => {
        if (!alive) return undefined
        viewRef.current ??= streetView(photoEl.current!)
        return viewRef.current.show(latitude, longitude)
      })
      .then((scene) => {
        if (!alive || scene === undefined) return
        if (!scene) setFound({ at, scene })
        else reveal = window.setTimeout(() => setFound({ at, scene }), REVEAL_DELAY)
      })
      .catch(() => alive && setFound({ at, scene: null }))
    return () => {
      alive = false
      window.clearTimeout(reveal)
    }
  }, [at, latitude, longitude])

  const scene = found?.at === at ? found.scene : undefined
  // 거리뷰가 든 칸(sp-photo)은 한 번 만든 것을 계속 쓰므로, 거리뷰가 없을 때도 지우지 않고 접어 둔다
  return (
    <div className={`sp-hero ${scene === undefined ? 'loading' : scene === null ? 'nophoto' : 'shown'}`}>
      <div className="sp-box">
        <div className="sp-photo" ref={photoEl} />
      </div>
      {scene && <div className="sp-date">{scene.date}</div>}
      {children}
    </div>
  )
}
