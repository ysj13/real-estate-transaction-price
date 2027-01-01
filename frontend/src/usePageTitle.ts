import { useEffect } from 'react'

/** 건물을 고르지 않았을 때의 제목. index.html 의 title 과 같은 글이다 */
const SITE_TITLE = '실거래뷰 - 아파트·오피스텔·빌라 실거래가 지도'

/**
 * 브라우저 탭의 제목을 바꾼다. 건물을 열면 그 건물의 제목(BuildingDetail.pageTitle)을, 닫으면 사이트 제목을 적는다.
 * 건물 주소로 바로 들어오면 서버가 이미 그 건물의 제목을 넣어 준다. 건물 정보를 받는 동안(undefined)에는 그 제목을 건드리지 않는다.
 *
 * @param title 건물의 제목. 건물을 고르지 않았으면 null, 아직 받는 중이면 undefined
 */
export function usePageTitle(title: string | null | undefined) {
  useEffect(() => {
    if (title !== undefined) document.title = title ?? SITE_TITLE
  }, [title])
}
