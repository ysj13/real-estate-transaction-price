let loading: Promise<void> | null = null

/**
 * 카카오맵 SDK 를 한 번만 불러온다. 키는 frontend/.env.local 의 VITE_KAKAO_MAP_KEY (JavaScript 키).
 * 카카오 개발자 콘솔의 JavaScript SDK 도메인에 지금 주소가 등록돼 있지 않으면 실패한다.
 */
export function loadKakaoMaps(): Promise<void> {
  loading ??= new Promise<void>((resolve, reject) => {
    const key = import.meta.env.VITE_KAKAO_MAP_KEY
    if (!key) {
      reject(new Error('VITE_KAKAO_MAP_KEY 가 없습니다'))
      return
    }
    const script = document.createElement('script')
    script.src = `https://dapi.kakao.com/v2/maps/sdk.js?autoload=false&appkey=${key}`
    script.onload = () => kakao.maps.load(resolve)
    script.onerror = () => {
      loading = null // 다음에 다시 시도할 수 있게
      reject(new Error('카카오맵 SDK 를 불러오지 못했습니다'))
    }
    document.head.appendChild(script)
  })
  return loading
}
