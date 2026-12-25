import { useEffect, useState } from 'react'
import { DEFAULT_HOUSING, isPyFiltered, PY_MAX } from '../mapUtil'
import type { DealKind, HousingType } from '../types'
import { useIsMobile } from '../useIsMobile'
import { BottomSheet } from './BottomSheet'

interface Choice<T> {
  value: T
  label: string
}
// 필터 선택지. 주거 형태는 거래를 수집한 것만 둔다. 거래 유형은 지도에 가격 하나로 적을 수 있는 것만 둔다 (월세는 가격이 둘이다)
const HOUSING: Choice<HousingType>[] = [
  { value: 'APT', label: '아파트' },
  { value: 'OFFI', label: '오피스텔' },
  { value: 'ROW', label: '연립·다세대' },
]
const DEALS: Choice<DealKind>[] = [
  { value: 'SALE', label: '매매' },
  { value: 'JEONSE', label: '전세' },
]
const DEFAULT_DEAL: DealKind = 'SALE'
const PY_TICKS = [10, 20, 30, 40, 50, 60]

const pyLabelOf = (lo: number, hi: number) => (!isPyFiltered(lo, hi) ? '평수' : lo === 0 ? `${hi}평 이하` : hi >= PY_MAX ? `${lo}평 이상` : `${lo}~${hi}평`)
/** 체크 하나를 뒤집은 결과. 고른 값은 목록 순서로 둔다 (같은 조합이면 같은 조회가 된다) */
const toggled = <T extends string>(choices: Choice<T>[], picked: T[], value: T) => choices.map((c) => c.value).filter((v) => (v === value ? !picked.includes(v) : picked.includes(v)))

/** 평수 범위를 고르는 양쪽 손잡이 막대 */
function PySlider({ lo, hi, onChange }: { lo: number; hi: number; onChange: (lo: number, hi: number) => void }) {
  return (
    <>
      <div className="range">
        <div className="track">
          <div className="fill" style={{ left: `${(lo / PY_MAX) * 100}%`, right: `${100 - (hi / PY_MAX) * 100}%` }} />
        </div>
        <input type="range" min={0} max={PY_MAX} step={5} value={lo} onChange={(e) => onChange(Math.min(Number(e.target.value), hi - 5), hi)} />
        <input type="range" min={0} max={PY_MAX} step={5} value={hi} onChange={(e) => onChange(lo, Math.max(Number(e.target.value), lo + 5))} />
      </div>
      <div className="ticks">
        {PY_TICKS.map((t) => (
          <span key={t} style={{ left: `${(t / PY_MAX) * 100}%` }}>
            {t}
            {t === PY_MAX ? '+' : ''}
          </span>
        ))}
      </div>
    </>
  )
}

type FilterKey = 'housing' | 'deal' | 'py'

interface Props {
  /** 고른 주거 형태들. 하나 이상 */
  housingTypes: HousingType[]
  onHousingTypesChange: (housingTypes: HousingType[]) => void
  /** 지도에 가격을 적는 거래 유형. 하나만 고른다 */
  dealKind: DealKind
  onDealKindChange: (dealKind: DealKind) => void
  pyLo: number
  pyHi: number
  onPyChange: (lo: number, hi: number) => void
}

/** 지도 위의 필터: 주거 형태(여러 개), 거래 유형(하나), 평수 범위. 폰 폭에서는 단추 하나로 접고 아래 시트에서 고른다 */
export function MapFilters(props: Props) {
  return useIsMobile() ? <FilterSheet {...props} /> : <FilterChips {...props} />
}

/** 폰 폭의 필터: 단추 하나를 누르면 시트가 올라온다. 시트에서 고른 것은 "적용"을 눌러야 지도에 반영된다 */
function FilterSheet({ housingTypes, onHousingTypesChange, dealKind, onDealKindChange, pyLo, pyHi, onPyChange }: Props) {
  /** 시트에서 고르는 중인 값. 시트가 닫혀 있으면 null */
  const [draft, setDraft] = useState<{ housing: HousingType[]; deal: DealKind; lo: number; hi: number } | null>(null)
  const changed = housingTypes.join() !== DEFAULT_HOUSING.join() || dealKind !== DEFAULT_DEAL || isPyFiltered(pyLo, pyHi)
  return (
    <>
      <button className={`chip filter-btn${changed ? ' changed' : ''}`} aria-label="필터" onClick={() => setDraft({ housing: housingTypes, deal: dealKind, lo: pyLo, hi: pyHi })}>
        <svg width="20" height="20" viewBox="0 0 20 20" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" aria-hidden="true">
          <path d="M3 6h8M15 6h2M3 14h2M9 14h8" />
          <circle cx="13" cy="6" r="2" />
          <circle cx="7" cy="14" r="2" />
        </svg>
      </button>
      {draft && (
        <BottomSheet dim onClose={() => setDraft(null)}>
          <div className="sheet-title">필터</div>
          <h4>주거 형태</h4>
          <div className="f-opts">
            {HOUSING.map((choice) => (
              <button
                key={choice.value}
                className={draft.housing.includes(choice.value) ? 'on' : ''}
                onClick={() => {
                  const next = toggled(HOUSING, draft.housing, choice.value)
                  // 하나는 늘 골라 두어야 해서 마지막 남은 하나는 눌러도 꺼지지 않는다
                  if (next.length > 0) setDraft({ ...draft, housing: next })
                }}
              >
                {choice.label}
              </button>
            ))}
          </div>
          <h4>거래 유형</h4>
          <div className="f-opts">
            {DEALS.map((choice) => (
              <button key={choice.value} className={draft.deal === choice.value ? 'on' : ''} onClick={() => setDraft({ ...draft, deal: choice.value })}>
                {choice.label}
              </button>
            ))}
          </div>
          <h4>
            평수 <small>{isPyFiltered(draft.lo, draft.hi) ? pyLabelOf(draft.lo, draft.hi) : '전체'}</small>
          </h4>
          <PySlider lo={draft.lo} hi={draft.hi} onChange={(lo, hi) => setDraft({ ...draft, lo, hi })} />
          <div className="f-foot">
            <button onClick={() => setDraft({ housing: DEFAULT_HOUSING, deal: DEFAULT_DEAL, lo: 0, hi: PY_MAX })}>초기화</button>
            <button
              className="f-apply"
              onClick={() => {
                if (draft.housing.join() !== housingTypes.join()) onHousingTypesChange(draft.housing)
                if (draft.deal !== dealKind) onDealKindChange(draft.deal)
                onPyChange(draft.lo, draft.hi)
                setDraft(null)
              }}
            >
              적용
            </button>
          </div>
        </BottomSheet>
      )}
    </>
  )
}

/** 넓은 화면의 필터: 필터마다 단추가 있고, 누르면 그 아래에 고르는 창이 뜬다 */
function FilterChips({ housingTypes, onHousingTypesChange, dealKind, onDealKindChange, pyLo, pyHi, onPyChange }: Props) {
  const [openFilter, setOpenFilter] = useState<FilterKey | null>(null)
  const filtering = isPyFiltered(pyLo, pyHi)

  // 필터 창은 바깥을 누르면 닫는다
  useEffect(() => {
    if (!openFilter) return
    const close = () => setOpenFilter(null)
    document.addEventListener('click', close)
    return () => document.removeEventListener('click', close)
  }, [openFilter])

  const pyLabel = pyLabelOf(pyLo, pyHi)
  const toggle = (key: FilterKey) => (e: React.MouseEvent) => {
    e.stopPropagation()
    setOpenFilter(openFilter === key ? null : key)
  }
  /**
   * 선택지를 고르는 필터. single 이면 하나만(라디오), 아니면 여러 개(체크박스)를 고른다.
   * 단추에는 고른 값만 적으므로, 무엇을 고르는 창인지는 창 맨 위의 제목으로 알린다
   */
  const choiceFilter = <T extends string>(key: FilterKey, title: string, choices: Choice<T>[], picked: T[], onChange: (values: T[]) => void, single = false) => {
    const on = choices.filter((choice) => picked.includes(choice.value))
    return (
      <div className="filter">
        <button className="chip" onClick={toggle(key)}>
          {/* 하나면 그 이름, 여럿이면 첫 이름과 나머지 개수 (아파트 외 1) */}
          {on.length > 1 ? `${on[0].label} 외 ${on.length - 1}` : on[0]?.label}
          <i>▾</i>
        </button>
        {openFilter === key && (
          <div className="pop card" onClick={(e) => e.stopPropagation()}>
            <div className="pop-title">{title}</div>
            {choices.map((choice) => {
              const checked = picked.includes(choice.value)
              return (
                <label key={choice.value}>
                  <input
                    type={single ? 'radio' : 'checkbox'}
                    checked={checked}
                    onChange={() => {
                      const next = single ? [choice.value] : toggled(choices, picked, choice.value)
                      // 하나는 늘 골라 두어야 해서 마지막 남은 하나는 눌러도 꺼지지 않는다
                      if (next.length > 0) onChange(next)
                    }}
                  />
                  {choice.label}
                </label>
              )
            })}
          </div>
        )}
      </div>
    )
  }

  return (
    <div className="filters">
      {choiceFilter('housing', '주거 형태', HOUSING, housingTypes, onHousingTypesChange)}
      {choiceFilter('deal', '거래 유형', DEALS, [dealKind], ([picked]) => onDealKindChange(picked), true)}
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
            <PySlider lo={pyLo} hi={pyHi} onChange={onPyChange} />
            <button className="sl-reset" onClick={() => onPyChange(0, PY_MAX)}>
              전체 평수
            </button>
          </div>
        )}
      </div>
    </div>
  )
}
