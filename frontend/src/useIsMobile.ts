import { useSyncExternalStore } from 'react'

/** 폰 폭의 기준. MapPage.css 의 @media (max-width: 767px) 와 같아야 한다 */
const query = window.matchMedia('(max-width: 767px)')

const subscribe = (onChange: () => void) => {
  query.addEventListener('change', onChange)
  return () => query.removeEventListener('change', onChange)
}

/** 폰 폭의 화면인가. 모양은 CSS 가 맡고, 이 값은 동작이 달라지는 곳(시트로 띄우기 등)에서만 쓴다 */
export function useIsMobile(): boolean {
  return useSyncExternalStore(subscribe, () => query.matches)
}
