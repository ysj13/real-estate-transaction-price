import { useLayoutEffect } from 'react'

// 시험 중: 아이폰 사파리에서 지도를 시계 줄 뒤까지 채운다. 주소에 ?under-clock 을 붙여 연 탭에서만 켠다.
// 페이지는 시계 줄 밑에서 시작하고 위로는 늘릴 수 없어서, 위에 여유(HEIGHT)를 두고 그만큼 내려 둔 채로 고정한다. 모양은 MapPage.css 의 html.under-clock 에 있다.
// 아이폰에서 괜찮으면 표시 없이 켜고, 아니면 이 파일과 그 모양을 지운다

/** 시계 줄의 높이. 가장 높은 기종에 맞춘다. 낮은 기종에서는 남는 만큼 화면 밖에 그려진다 */
const HEIGHT = 62
/** 단지를 열면 주소의 ?under-clock 이 사라지므로 처음 열 때의 값을 쓴다 */
const requested = new URLSearchParams(window.location.search).has('under-clock')

/** 지도를 만들기 전에 자리를 잡아야 해서 지도를 만드는 useEffect 보다 먼저 도는 useLayoutEffect 를 쓴다 */
export function useMapUnderClock(mobile: boolean) {
  useLayoutEffect(() => {
    if (!requested || !mobile) return
    const root = document.documentElement
    const isTyping = () => document.activeElement instanceof HTMLInputElement
    const hold = () => {
      if (!isTyping() && window.scrollY !== HEIGHT) window.scrollTo(0, HEIGHT)
    }
    const turnOff = () => {
      window.removeEventListener('scroll', hold)
      window.removeEventListener('focusout', hold)
      root.classList.remove('under-clock')
      window.scrollTo(0, 0)
    }
    root.style.setProperty('--clock-height', `${HEIGHT}px`)
    root.classList.add('under-clock')
    window.scrollTo(0, HEIGHT)
    // 브라우저가 내려 두는 것을 받아 주지 않으면 검색창이 밀려 내려와 있으므로 원래 모양으로 돌린다
    if (Math.abs(window.scrollY - HEIGHT) > 1) {
      turnOff()
      return
    }
    // 시계를 누르거나 글자를 치면 브라우저가 위치를 옮기므로 되돌린다. 글자를 치는 동안에는 건드리지 않는다
    window.addEventListener('scroll', hold)
    window.addEventListener('focusout', hold)
    return turnOff
  }, [mobile])
}
