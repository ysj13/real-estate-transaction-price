import type { SearchResult } from './types'

// 최근 검색: 검색 결과에서 고른 지역과 단지를 이 브라우저에만 적어 둔다 (서버로 보내지 않는다).
// 친 글자가 아니라 고른 것을 적으므로, 다시 누르면 검색을 거치지 않고 바로 그 지역이나 단지로 간다

export type Recent = { kind: 'region'; region: SearchResult['regions'][number] } | { kind: 'building'; building: SearchResult['buildings'][number] }

const STORAGE_KEY = 'recent-searches'
/** 적어 두는 개수. 넘치면 오래된 것부터 버린다 */
const MAX_RECENTS = 8

/** 같은 것인지 견주는 열쇠 */
export const recentKey = (r: Recent) => (r.kind === 'region' ? `region:${r.region.code}` : `building:${r.building.id}`)

export function loadRecents(): Recent[] {
  try {
    const saved: unknown = JSON.parse(localStorage.getItem(STORAGE_KEY) ?? '[]')
    return Array.isArray(saved) ? (saved as Recent[]) : []
  } catch {
    return [] // 저장소를 못 쓰거나 적힌 값이 깨졌으면 없는 것으로 본다
  }
}

function save(list: Recent[]): Recent[] {
  try {
    localStorage.setItem(STORAGE_KEY, JSON.stringify(list))
  } catch {
    // 저장소를 못 쓰는 브라우저(사생활 보호 모드 등)에서는 이번 화면에서만 기억한다
  }
  return list
}

/** 맨 앞에 넣는다. 이미 있던 것이면 앞으로 옮긴다 */
export function addRecent(list: Recent[], recent: Recent): Recent[] {
  return save([recent, ...list.filter((r) => recentKey(r) !== recentKey(recent))].slice(0, MAX_RECENTS))
}

export function removeRecent(list: Recent[], recent: Recent): Recent[] {
  return save(list.filter((r) => recentKey(r) !== recentKey(recent)))
}

export function clearRecents(): Recent[] {
  return save([])
}
