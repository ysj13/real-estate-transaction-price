import { keepPreviousData, useQuery } from '@tanstack/react-query'
import { useEffect, useState } from 'react'
import { fetchSearch } from '../api/client'
import type { HousingType, SearchResult } from '../types'

interface Props {
  housingTypes: HousingType[]
  onPickRegion: (region: SearchResult['regions'][number]) => void
  onPickBuilding: (id: number) => void
}

/** 지도 위의 검색창. 단지 이름이나 지역 이름으로 찾고, 고른 지역이나 단지를 알려 준다 */
export function SearchBox({ housingTypes, onPickRegion, onPickBuilding }: Props) {
  const [word, setWord] = useState('')
  /** 입력이 잠깐 멈췄을 때의 검색어. 글자마다 조회하지 않으려고 따로 둔다 */
  const [searchWord, setSearchWord] = useState('')
  useEffect(() => {
    const timer = setTimeout(() => setSearchWord(word.trim()), 200)
    return () => clearTimeout(timer)
  }, [word])
  const searchQuery = useQuery({
    queryKey: ['search', searchWord, housingTypes],
    queryFn: ({ signal }) => fetchSearch(searchWord, housingTypes, signal),
    enabled: searchWord.length > 0,
    placeholderData: keepPreviousData,
    staleTime: 60_000,
  })
  const [showResults, setShowResults] = useState(false)

  const found = searchWord && word.trim() ? searchQuery.data : undefined
  const hasHits = !!found && found.regions.length + found.buildings.length > 0

  return (
    <div className="card search">
      <svg className="search-icon" width="18" height="18" viewBox="0 0 18 18" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" aria-hidden="true">
        <circle cx="8" cy="8" r="5.5" />
        <path d="M12.2 12.2L16 16" />
      </svg>
      <input
        type="search"
        placeholder="단지 이름이나 동 이름 검색"
        autoComplete="off"
        value={word}
        onChange={(e) => {
          setWord(e.target.value)
          setShowResults(true)
        }}
      />
      {showResults && hasHits && (
        <div className="results">
          {found.regions.map((r) => (
            <button
              key={r.code}
              onClick={() => {
                setShowResults(false)
                setWord(r.name)
                onPickRegion(r)
              }}
            >
              <span>
                <i>지역</i>
                {r.name}
              </span>
              <small>{r.parentName}</small>
            </button>
          ))}
          {found.buildings.map((b) => (
            <button
              key={b.id}
              onClick={() => {
                setShowResults(false)
                setWord(b.name)
                onPickBuilding(b.id)
              }}
            >
              <span>{b.name}</span>
              <small>
                {b.regionName ? `${b.regionName.split(' ').slice(1).join(' ')} ` : ''}
                {b.legalDongName}
              </small>
            </button>
          ))}
        </div>
      )}
      {showResults && found && !hasHits && !searchQuery.isFetching && <div className="results empty">검색 결과가 없습니다</div>}
    </div>
  )
}
