import { useEffect, useState } from 'react'
import { isPyFiltered, PY_MAX } from '../mapUtil'
import type { HousingType } from '../types'

interface Choice<T> {
  value: T
  label: string
  /** 아직 고를 수 없는 선택지 */
  todo?: boolean
}
// 필터 선택지. 주거 형태는 거래를 수집한 것만 둔다. 거래 유형은 매매만 켜 두고 나머지는 자리만 잡아 둔다
const HOUSING: Choice<HousingType>[] = [
  { value: 'APT', label: '아파트' },
  { value: 'OFFI', label: '오피스텔' },
  { value: 'ROW', label: '연립·다세대' },
]
const DEALS: Choice<string>[] = [
  { value: 'SALE', label: '매매' },
  { value: 'JEONSE', label: '전세', todo: true },
  { value: 'MONTHLY', label: '월세', todo: true },
]
const PY_TICKS = [10, 20, 30, 40, 50, 60]

type FilterKey = 'housing' | 'deal' | 'py'

interface Props {
  /** 고른 주거 형태들. 하나 이상 */
  housingTypes: HousingType[]
  onHousingTypesChange: (housingTypes: HousingType[]) => void
  pyLo: number
  pyHi: number
  onPyChange: (lo: number, hi: number) => void
}

/** 지도 위의 필터: 주거 형태(여러 개), 거래 유형, 평수 범위 */
export function MapFilters({ housingTypes, onHousingTypesChange, pyLo, pyHi, onPyChange }: Props) {
  const [openFilter, setOpenFilter] = useState<FilterKey | null>(null)
  const filtering = isPyFiltered(pyLo, pyHi)

  // 필터 창은 바깥을 누르면 닫는다
  useEffect(() => {
    if (!openFilter) return
    const close = () => setOpenFilter(null)
    document.addEventListener('click', close)
    return () => document.removeEventListener('click', close)
  }, [openFilter])

  // 주거 형태 단추의 글자: 하나면 그 이름, 여럿이면 첫 이름과 나머지 개수 (아파트 외 1)
  const pickedHousing = HOUSING.filter((choice) => housingTypes.includes(choice.value))
  const housingLabel = pickedHousing.length > 1 ? `${pickedHousing[0].label} 외 ${pickedHousing.length - 1}` : pickedHousing[0]?.label
  const pyLabel = !filtering ? '평수' : pyLo === 0 ? `${pyHi}평 이하` : pyHi >= PY_MAX ? `${pyLo}평 이상` : `${pyLo}~${pyHi}평`
  const toggle = (key: FilterKey) => (e: React.MouseEvent) => {
    e.stopPropagation()
    setOpenFilter(openFilter === key ? null : key)
  }
  /** 하나를 고르는 목록 필터. 고르면 창을 닫는다 */
  const listFilter = <T extends string>(key: FilterKey, choices: Choice<T>[], picked: T, onPick: (value: T) => void) => (
    <div className="filter">
      <button className="chip" onClick={toggle(key)}>
        {choices.find((choice) => choice.value === picked)?.label}
        <i>▾</i>
      </button>
      {openFilter === key && (
        <div className="pop card" onClick={(e) => e.stopPropagation()}>
          {choices.map((choice) => (
            <button
              key={choice.value}
              disabled={choice.todo}
              className={choice.value === picked ? 'on' : ''}
              onClick={() => {
                onPick(choice.value)
                setOpenFilter(null)
              }}
            >
              {choice.label}
              {choice.value === picked ? <span>✓</span> : choice.todo && <small>준비 중</small>}
            </button>
          ))}
        </div>
      )}
    </div>
  )

  return (
    <div className="filters">
      <div className="filter">
        <button className="chip" onClick={toggle('housing')}>
          {housingLabel}
          <i>▾</i>
        </button>
        {openFilter === 'housing' && (
          <div className="pop card" onClick={(e) => e.stopPropagation()}>
            {HOUSING.map((choice) => {
              const checked = housingTypes.includes(choice.value)
              return (
                <label key={choice.value}>
                  {/* 하나는 늘 골라 두어야 해서 마지막 남은 하나는 끌 수 없다 */}
                  <input
                    type="checkbox"
                    checked={checked}
                    disabled={checked && housingTypes.length === 1}
                    onChange={() =>
                      // 고른 순서와 상관없이 목록 순서로 넘긴다. 같은 조합이면 같은 조회가 된다
                      onHousingTypesChange(
                        HOUSING.map((c) => c.value).filter((value) => (value === choice.value ? !checked : housingTypes.includes(value))),
                      )
                    }
                  />
                  {choice.label}
                </label>
              )
            })}
          </div>
        )}
      </div>
      {listFilter('deal', DEALS, 'SALE', () => {})}
      <div className="filter">
        <button className={`chip${filtering ? ' on' : ''}`} onClick={toggle('py')}>
          <span>{pyLabel}</span>
          <i>▾</i>
        </button>
        {openFilter === 'py' && (
          <div className="pop card slider-pop" onClick={(e) => e.stopPropagation()}>
            <div className="sl-head">
              <b>{filtering ? pyLabel : '전체 평수'}</b>
              <small>공급 평형 기준 (전용면적으로 추정)</small>
            </div>
            <div className="range">
              <div className="track">
                <div className="fill" style={{ left: `${(pyLo / PY_MAX) * 100}%`, right: `${100 - (pyHi / PY_MAX) * 100}%` }} />
              </div>
              <input type="range" min={0} max={PY_MAX} step={5} value={pyLo} onChange={(e) => onPyChange(Math.min(Number(e.target.value), pyHi - 5), pyHi)} />
              <input type="range" min={0} max={PY_MAX} step={5} value={pyHi} onChange={(e) => onPyChange(pyLo, Math.max(Number(e.target.value), pyLo + 5))} />
            </div>
            <div className="ticks">
              {PY_TICKS.map((t) => (
                <span key={t} style={{ left: `${(t / PY_MAX) * 100}%` }}>
                  {t}
                  {t === PY_MAX ? '+' : ''}
                </span>
              ))}
            </div>
            <button className="sl-reset" onClick={() => onPyChange(0, PY_MAX)}>
              전체 평수
            </button>
          </div>
        )}
      </div>
    </div>
  )
}
