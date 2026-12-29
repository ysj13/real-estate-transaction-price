// 건물 하나에 보여 줄 네이버 거리뷰 장면을 고른다.

/** 장면 하나를 찾을 때 기다리는 최대 시간 (ms) */
const FIND_TIMEOUT = 1500

/** 고른 장면. date 는 촬영 연월 (예: 2026.01) */
export interface Scene {
  date: string
}

/**
 * 거리뷰 칸 하나를 맡아 건물의 장면을 띄운다. 거리뷰는 처음 쓸 때 만들고 그 뒤로는 위치만 옮긴다.
 * 장면은 건물 좌표에서 가장 가까운 것을 고르고, 시선은 장면을 찍은 자리에서 건물 쪽으로 돌린다
 */
export function streetView(el: HTMLElement) {
  let pano: naver.maps.Panorama | null = null
  let settled: ((found: boolean) => void) | null = null

  /** 그 자리에서 가장 가까운 장면으로 옮긴다. 장면이 없거나 제때 오지 않으면 false */
  function move(position: naver.maps.LatLng): Promise<boolean> {
    return new Promise((resolve) => {
      const done = (found: boolean) => {
        window.clearTimeout(limit)
        settled = null
        resolve(found)
      }
      const limit = window.setTimeout(() => done(false), FIND_TIMEOUT)
      settled = done
      if (pano) return pano.setPosition(position)
      // 크기를 직접 알려 준다. 맡겨 두면 화면에 보이는 크기를 재는데, 카드가 펴지는 도중이면 작게 잡힌다
      pano = new naver.maps.Panorama(el, {
        size: { width: el.offsetWidth, height: el.offsetHeight },
        position,
        pov: { pan: 0, tilt: 12, fov: 100 },
        flightSpot: false,
        aroundControl: false,
        zoomControl: false,
      })
      naver.maps.Event.addListener(pano, 'pano_status', (status) => settled?.(status === 'OK'))
    })
  }

  return {
    /** 그 건물의 장면을 띄운다. 거리뷰가 없는 곳이면 null */
    async show(latitude: number, longitude: number): Promise<Scene | null> {
      if (!(await move(new naver.maps.LatLng(latitude, longitude))) || !pano) return null
      const location = pano.getLocation()
      // 장면을 찍은 자리에서 건물이 있는 방향 (북쪽이 0도, 시계 방향). 가까운 거리라 평면으로 어림한다. 멀리서 볼수록 시선을 덜 올린다
      const dy = (latitude - location.coord.y) * 111_000
      const dx = (longitude - location.coord.x) * 111_000 * Math.cos((latitude * Math.PI) / 180)
      pano.setPov({ pan: ((Math.atan2(dx, dy) * 180) / Math.PI + 360) % 360, tilt: Math.hypot(dx, dy) > 60 ? 8 : 15, fov: 100 })
      return { date: location.photodate.slice(0, 7).replace('-', '.') }
    },
  }
}
