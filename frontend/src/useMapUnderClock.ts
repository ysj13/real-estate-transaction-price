import { useLayoutEffect } from 'react'

// 아이폰 사파리에서 지도를 시계 줄 뒤까지 채운다.
// 페이지는 시계 줄 밑에서 시작하고 위로는 늘릴 수 없어서, 위에 여유(HEIGHT)를 두고 그만큼 내려 둔 채로 고정한다. 모양은 MapPage.css 의 html.under-clock 에 있다.

/** 시계 줄의 높이. 가장 높은 기종에 맞춘다. 낮은 기종에서는 남는 만큼 화면 밖에 그려진다 */
const HEIGHT = 62
// 시험 중: 주소에 ?hold-typing 을 붙여 연 탭에서는 글자를 치는 동안에도 화면 위치를 되돌린다.
// 검색창을 누르면 사파리가 화면을 맨 위로 옮겨서 검색창이 시계 줄 높이만큼 내려오기 때문이다. 확인되면 표시 없이 켜고 이 값을 지운다
const holdWhileTyping = new URLSearchParams(window.location.search).has('hold-typing')
/** 아이폰·아이패드의 브라우저인가. MapPage.css 의 @supports 와 같은 기준이다 */
const isAppleMobile = () => CSS.supports('-webkit-touch-callout', 'none')

/** 지도를 만들기 전에 자리를 잡아야 해서 지도를 만드는 useEffect 보다 먼저 도는 useLayoutEffect 를 쓴다 */
export function useMapUnderClock(mobile: boolean) {
  useLayoutEffect(() => {
    if (!mobile || !isAppleMobile()) return
    const root = document.documentElement
    const isTyping = () => !holdWhileTyping && document.activeElement instanceof HTMLInputElement
    const hold = () => {
      if (!isTyping() && window.scrollY !== HEIGHT) window.scrollTo(0, HEIGHT)
    }
    // 눕혔다 세우면 지도가 먼저 크기를 재고 그 뒤에 여기서 칸의 높이가 바뀐다. 다시 재게 하지 않으면 지도 아래에 빈 띠가 남는다
    const remeasureMap = () => window.dispatchEvent(new Event('resize'))
    const turnOff = () => {
      window.removeEventListener('scroll', hold)
      window.removeEventListener('focusout', hold)
      root.classList.remove('under-clock')
      window.scrollTo(0, 0)
      remeasureMap()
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
    remeasureMap()
    return turnOff
  }, [mobile])
}
