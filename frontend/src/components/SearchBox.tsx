import { keepPreviousData, useInfiniteQuery } from '@tanstack/react-query'
import { useEffect, useRef, useState } from 'react'
import { fetchSearch } from '../api/client'
import type { MapCenter } from '../api/client'
import { addRecent, clearRecents, loadRecents, recentKey, removeRecent } from '../recentSearches'
import type { Recent } from '../recentSearches'
import type { HousingType, SearchResult } from '../types'

interface Props {
  housingTypes: HousingType[]
  /** 지금 지도의 중심. 가까운 결과를 먼저 받으려고 검색할 때 읽는다. 지도가 아직 없으면 null */
  getCenter: () => MapCenter | null
  onPickRegion: (region: SearchResult['regions'][number]) => void
  onPickBuilding: (id: number) => void
}

const nameOf = (r: Recent) => (r.kind === 'region' ? r.region.name : r.building.name)

/** 이름에서 검색어와 같은 부분을 굵게 적는다. 대소문자는 가리지 않는다. 그대로 들어 있지 않으면(띄어쓰기가 다르면) 이름만 적는다 */
function Name({ name, word }: { name: string; word: string }) {
  const start = word ? name.toLowerCase().indexOf(word.toLowerCase()) : -1
  if (start < 0) return <>{name}</>
  return (
    <>
      {name.slice(0, start)}
      <b>{name.slice(start, start + word.length)}</b>
      {name.slice(start + word.length)}
    </>
  )
}

/** 결과 한 줄의 내용: 윗줄에 이름, 아랫줄에 어디에 있는지. tagged 면 지역 이름 앞에 꼬리표를 단다 (묶음 제목이 없는 최근 검색에서 쓴다) */
function RowText({ item, word = '', tagged = false }: { item: Recent; word?: string; tagged?: boolean }) {
  if (item.kind === 'region')
    return (
      <>
        <span>
          {tagged && <i>지역</i>}
          <Name name={item.region.name} word={word} />
        </span>
        <small>{item.region.parentName}</small>
      </>
    )
  const b = item.building
  return (
    <>
      <span>
        <Name name={b.name} word={word} />
      </span>
      <small>
        {b.regionName ? `${b.regionName} ` : ''}
        {b.legalDongName}
      </small>
    </>
  )
}

/**
 * 지도 위의 검색창. 단지 이름이나 지역 이름으로 찾고, 고른 지역이나 단지를 알려 준다.
 * 아무것도 치지 않고 검색창을 누르면 앞서 고른 것들(최근 검색)을 보여 준다
 */
export function SearchBox({ housingTypes, getCenter, onPickRegion, onPickBuilding }: Props) {
  const [word, setWord] = useState('')
  /** 입력이 잠깐 멈췄을 때의 검색어. 글자마다 조회하지 않으려고 따로 둔다 */
  const [searchWord, setSearchWord] = useState('')
  useEffect(() => {
    const timer = setTimeout(() => setSearchWord(word.trim()), 200)
    return () => clearTimeout(timer)
  }, [word])
  /** 찾기 시작한 순간의 지도 중심. "더 보기"로 이어 받을 때도 같은 중심을 써야 순서가 이어진다 */
  const centerRef = useRef<MapCenter | null>(null)
  // 단지는 5개씩 받는다. 쪽 번호는 지금까지 받은 단지 수(건너뛸 수)다
  const searchQuery = useInfiniteQuery({
    queryKey: ['search', searchWord, housingTypes],
    // 중심은 조회 키에 넣지 않는다. 지도를 옮길 때마다 다시 찾지 않고, 찾는 순간의 중심만 쓴다
    queryFn: ({ pageParam, signal }) => {
      if (pageParam === 0) centerRef.current = getCenter()
      return fetchSearch(searchWord, housingTypes, centerRef.current, pageParam, signal)
    },
    initialPageParam: 0,
    getNextPageParam: (lastPage, pages) => (lastPage.hasMoreBuildings ? pages.reduce((count, page) => count + page.buildings.length, 0) : undefined),
    enabled: searchWord.length > 0,
    placeholderData: keepPreviousData,
    staleTime: 60_000,
  })
  const [showResults, setShowResults] = useState(false)
  /** 검색창에 들어와 있는가. 들어와 있고 친 글자가 없으면 최근 검색을 보여 준다 */
  const [focused, setFocused] = useState(false)
  const [recents, setRecents] = useState(loadRecents)
  const inputRef = useRef<HTMLInputElement>(null)

  const pages = searchWord && word.trim() ? searchQuery.data?.pages : undefined
  // 지역은 쪽마다 같으므로 첫 쪽의 것을 쓴다
  const regionHits: Recent[] = (pages?.[0].regions ?? []).map((region) => ({ kind: 'region', region }))
  // 단지는 받은 순서(이름이 맞는 것, 찾은 지역 안의 것, 가까운 것)대로 한 구역에 적는다
  const buildingHits: Recent[] = (pages ?? []).flatMap((page) => page.buildings).map((building) => ({ kind: 'building', building }))
  /** 결과의 구역. 빈 구역은 그리지 않는다. 단지 구역 끝에는 더 받을 것이 있으면 "더 보기"를 둔다 */
  const groups = [
    { title: '지역', items: regionHits, hasMore: false },
    { title: '단지', items: buildingHits, hasMore: searchQuery.hasNextPage },
  ].filter((group) => group.items.length > 0)
  const showsRecents = focused && !word.trim() && recents.length > 0

  /** 고른 것을 최근 검색 맨 앞에 적고 그 지역이나 단지로 간다 */
  const pick = (item: Recent) => {
    setShowResults(false)
    setWord(nameOf(item))
    setRecents(addRecent(recents, item))
    inputRef.current?.blur()
    if (item.kind === 'region') onPickRegion(item.region)
    else onPickBuilding(item.building.id)
  }

  return (
    <div
      className="card search"
      onFocus={() => setFocused(true)}
      onBlur={(e) => {
        if (!e.currentTarget.contains(e.relatedTarget)) setFocused(false)
      }}
    >
      <svg className="search-icon" width="18" height="18" viewBox="0 0 18 18" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" aria-hidden="true">
        <circle cx="8" cy="8" r="5.5" />
        <path d="M12.2 12.2L16 16" />
      </svg>
      <input
        ref={inputRef}
        type="search"
        placeholder="단지 이름이나 동 이름 검색"
        autoComplete="off"
        value={word}
        onChange={(e) => {
          setWord(e.target.value)
          setShowResults(true)
        }}
      />
      {showsRecents && (
        // 목록을 눌러도 검색창에서 나간 것으로 치지 않는다. 그러지 않으면 누르는 순간 목록이 먼저 사라진다
        <div className="results" onMouseDown={(e) => e.preventDefault()}>
          <div className="results-head">
            최근 검색
            <button onClick={() => setRecents(clearRecents())}>전체 삭제</button>
          </div>
          {recents.map((item) => (
            <div className="recent" key={recentKey(item)}>
              <button onClick={() => pick(item)}>
                <RowText item={item} tagged />
              </button>
              <button className="recent-remove" aria-label={`${nameOf(item)} 지우기`} onClick={() => setRecents(removeRecent(recents, item))}>
                <svg width="10" height="10" viewBox="0 0 12 12" aria-hidden="true">
                  <path d="M1.5 1.5l9 9M10.5 1.5l-9 9" stroke="currentColor" strokeWidth="1.6" strokeLinecap="round" />
                </svg>
              </button>
            </div>
          ))}
        </div>
      )}
      {showResults && groups.length > 0 && (
        // 목록을 눌러도 검색창에서 나간 것으로 치지 않는다 ("더 보기"를 눌러도 입력하던 자리가 남는다)
        <div className="results" onMouseDown={(e) => e.preventDefault()}>
          {groups.map((group) => (
            <div className="results-group" key={group.title}>
              <div className="results-head">{group.title}</div>
              {group.items.map((item) => (
                <button key={recentKey(item)} onClick={() => pick(item)}>
                  <RowText item={item} word={searchWord} />
                </button>
              ))}
              {group.hasMore && (
                <button className="results-more" disabled={searchQuery.isFetchingNextPage} onClick={() => searchQuery.fetchNextPage()}>
                  더 보기
                </button>
              )}
            </div>
          ))}
        </div>
      )}
      {showResults && pages && !groups.length && !searchQuery.isFetching && <div className="results empty">검색 결과가 없습니다</div>}
    </div>
  )
}
