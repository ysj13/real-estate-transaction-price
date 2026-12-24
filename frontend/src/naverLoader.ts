let loading: Promise<void> | null = null

/** Map Style Editor 에서 발행한 스타일 ID (VITE_NAVER_MAP_STYLE_ID). 없으면 네이버 기본 모양으로 그린다 */
export const naverStyleId: string | undefined = import.meta.env.VITE_NAVER_MAP_STYLE_ID || undefined

/**
 * 네이버 지도 SDK 를 한 번만 불러온다. 키는 frontend/.env.local 의 VITE_NAVER_MAP_CLIENT_ID (Client ID).
 * 네이버 클라우드 콘솔의 Web 서비스 URL 에 지금 주소가 등록돼 있지 않으면 인증에 실패한다.
 * 맞춤 스타일은 GL 방식 지도에서만 되므로 gl 모듈을, 거리뷰를 쓰려고 panorama 모듈을 같이 불러온다.
 */
export function loadNaverMaps(): Promise<void> {
  loading ??= new Promise<void>((resolve, reject) => {
    const key = import.meta.env.VITE_NAVER_MAP_CLIENT_ID
    if (!key) {
      reject(new Error('VITE_NAVER_MAP_CLIENT_ID 가 없습니다'))
      return
    }
    const fail = (message: string) => {
      loading = null // 다음에 다시 시도할 수 있게
      reject(new Error(message))
    }
    const hooks = window as unknown as Record<string, () => void>
    hooks.__naverMapsReady = () => resolve()
    hooks.navermap_authFailure = () => fail('네이버 지도 인증에 실패했습니다 (Client ID 또는 Web 서비스 URL 확인)')
    const script = document.createElement('script')
    script.src = `https://oapi.map.naver.com/openapi/v3/maps.js?ncpKeyId=${key}&callback=__naverMapsReady&submodules=gl,panorama`
    script.onerror = () => fail('네이버 지도 SDK 를 불러오지 못했습니다')
    document.head.appendChild(script)
  })
  return loading
}
