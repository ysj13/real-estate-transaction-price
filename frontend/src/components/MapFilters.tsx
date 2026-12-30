import { useEffect, useState } from 'react'
import { DEAL_KINDS, DEFAULT_FILTER, fullRanges, isNarrowed, priceRangeKeys, RANGES, rangeText } from '../mapUtil'
import type { MapFilter, Range, RangeKey } from '../mapUtil'
import type { HousingType } from '../types'
import { useIsMobile } from '../useIsMobile'
import { BottomSheet } from './BottomSheet'

// 주거 형태는 거래를 수집한 것만 둔다
const HOUSING: { value: HousingType; label: string }[] = [
  { value: 'APT', label: '아파트' },
  { value: 'OFFI', label: '오피스텔' },
  { value: 'ROW', label: '연립·다세대' },
]
const DEALS = DEAL_KINDS.map(({ kind, label }) => ({ value: kind, label }))
/** 평수를 한 번에 고르는 단추. 눈금의 몇 번째부터 몇 번째까지인지로 적는다 */
const PY_PRESETS: { range: Range; label: string }[] = [
  { range: [0, 4], label: '20평 미만' },
  { range: [4, 6], label: '20평대' },
  { range: [6, 8], label: '30평대' },
  { range: [8, 10], label: '40평대' },
  { range: [10, 12], label: '50평 이상' },
]
const PY_FULL = fullRanges().PY

/** 체크 하나를 뒤집은 결과. 고른 값은 목록 순서로 둔다 (같은 조합이면 같은 조회가 된다). 하나는 늘 골라 두어야 해서 마지막 남은 하나를 끄면 null */
function toggled<T extends string>(choices: { value: T }[], picked: T[], value: T): T[] | null {
  const next = choices.map((c) => c.value).filter((v) => (v === value ? !picked.includes(v) : picked.includes(v)))
  return next.length ? next : null
}
const sameList = (a: string[], b: string[]) => a.join() === b.join()
const housingChanged = (filter: MapFilter) => !sameList(filter.housingTypes, DEFAULT_FILTER.housingTypes)
const dealKindsChanged = (filter: MapFilter) => !sameList(filter.dealKinds, DEFAULT_FILTER.dealKinds)
const pyNarrowed = (filter: MapFilter) => isNarrowed('PY', filter.ranges.PY)
/** 고른 거래 유형의 가격 범위 중 좁혀진 것 */
const narrowedPrices = (filter: MapFilter) => priceRangeKeys(filter.dealKinds).filter((key) => isNarrowed(key, filter.ranges[key]))
/** 거래 유형이나 가격 범위(고르지 않은 유형의 것도)가 처음과 다른가. 거래 유형 초기화 단추를 켤지 정한다 */
const dealChanged = (filter: MapFilter) => dealKindsChanged(filter) || (Object.keys(RANGES) as RangeKey[]).some((key) => key !== 'PY' && isNarrowed(key, filter.ranges[key]))
/** 바꾼 필터의 수: 주거 형태, 거래 유형, 가격, 평수 */
const changedCount = (filter: MapFilter) => [housingChanged(filter), dealKindsChanged(filter), narrowedPrices(filter).length > 0, pyNarrowed(filter)].filter(Boolean).length

/** 거래 유형 단추의 글: 고른 유형들과, 좁힌 가격 범위 (하나면 그 범위, 여럿이면 개수) */
function dealChipText(filter: MapFilter): string {
  const names = DEALS.filter((d) => filter.dealKinds.includes(d.value))
    .map((d) => d.label)
    .join('·')
  const keys = narrowedPrices(filter)
  if (!keys.length) return names
  if (keys.length > 1) return `${names} · 가격 조건 ${keys.length}`
  // 유형을 여럿 골랐거나 월세면 어느 값의 범위인지 적는다
  const titled = filter.dealKinds.length > 1 || filter.dealKinds[0] === 'MONTHLY_RENT'
  return `${names} · ${titled ? `${RANGES[keys[0]].title} ` : ''}${rangeText(keys[0], filter.ranges[keys[0]])}`
}

/** 범위 하나를 고르는 양쪽 손잡이 막대. 제목 오른쪽에 고른 범위를 적는다 */
function RangeSlider({ rangeKey, range, onChange }: { rangeKey: RangeKey; range: Range; onChange: (range: Range) => void }) {
  const { title, steps, text, ticks } = RANGES[rangeKey]
  const last = steps.length - 1
  const [lo, hi] = range
  return (
    <div className="slider">
      <h4>
        {title}
        <b>{rangeText(rangeKey, range)}</b>
      </h4>
      <div className="range">
        <div className="track">
          <div className="fill" style={{ left: `${(lo / last) * 100}%`, right: `${100 - (hi / last) * 100}%` }} />
        </div>
        <input type="range" min={0} max={last} step={1} value={lo} aria-label={`${title} 최소`} onChange={(e) => onChange([Math.min(Number(e.target.value), hi - 1), hi])} />
        <input type="range" min={0} max={last} step={1} value={hi} aria-label={`${title} 최대`} onChange={(e) => onChange([lo, Math.max(Number(e.target.value), lo + 1)])} />
      </div>
      <div className="ticks">
        {ticks.map((n) => (
          <span key={n} style={{ left: `${(n / last) * 100}%` }}>
            {n === 0 ? '0' : text(steps[n])}
            {n === last ? '+' : ''}
          </span>
        ))}
      </div>
    </div>
  )
}

/** 여러 개를 고르는 알약 단추 줄 */
function Pills<T extends string>({ choices, picked, onChange }: { choices: { value: T; label: string }[]; picked: T[]; onChange: (picked: T[]) => void }) {
  return (
    <div className="pills one-line">
      {choices.map((choice) => (
        <button
          key={choice.value}
          className={`pill${picked.includes(choice.value) ? ' on' : ''}`}
          aria-pressed={picked.includes(choice.value)}
          onClick={() => {
            const next = toggled(choices, picked, choice.value)
            if (next) onChange(next)
          }}
        >
          {choice.label}
        </button>
      ))}
    </div>
  )
}

interface SectionProps {
  filter: MapFilter
  onChange: (filter: MapFilter) => void
}
const withRange = (filter: MapFilter, key: RangeKey, range: Range): MapFilter => ({ ...filter, ranges: { ...filter.ranges, [key]: range } })

/** 거래 유형(여러 개)과, 고른 유형마다의 가격 막대 (월세는 보증금과 월세 둘) */
function DealSection({ filter, onChange }: SectionProps) {
  return (
    <div className="f-section">
      <h4>거래 유형</h4>
      <Pills choices={DEALS} picked={filter.dealKinds} onChange={(dealKinds) => onChange({ ...filter, dealKinds })} />
      <div className="prices">
        {priceRangeKeys(filter.dealKinds).map((key) => (
          <RangeSlider key={key} rangeKey={key} range={filter.ranges[key]} onChange={(range) => onChange(withRange(filter, key, range))} />
        ))}
      </div>
    </div>
  )
}
function HousingSection({ filter, onChange }: SectionProps) {
  return (
    <div className="f-section">
      <h4>주거 형태</h4>
      <Pills choices={HOUSING} picked={filter.housingTypes} onChange={(housingTypes) => onChange({ ...filter, housingTypes })} />
    </div>
  )
}
/** 평수 막대와 한 번에 고르는 단추들. 평수는 공급 평형 기준이고 전용면적으로 어림한 값이다 */
function PySection({ filter, onChange }: SectionProps) {
  const [lo, hi] = filter.ranges.PY
  return (
    <div className="f-section">
      <RangeSlider rangeKey="PY" range={filter.ranges.PY} onChange={(range) => onChange(withRange(filter, 'PY', range))} />
      <div className="pills">
        <button className={`pill${pyNarrowed(filter) ? '' : ' on'}`} onClick={() => onChange(withRange(filter, 'PY', PY_FULL))}>
          전체
        </button>
        {PY_PRESETS.map(({ range, label }) => (
          <button key={label} className={`pill${lo === range[0] && hi === range[1] ? ' on' : ''}`} onClick={() => onChange(withRange(filter, 'PY', range))}>
            {label}
          </button>
        ))}
      </div>
    </div>
  )
}

type Scope = 'all' | 'deal' | 'housing' | 'py'
/** 그 범위의 필터만 처음으로 되돌린 것 */
function reset(filter: MapFilter, scope: Scope): MapFilter {
  if (scope === 'all') return DEFAULT_FILTER
  if (scope === 'housing') return { ...filter, housingTypes: DEFAULT_FILTER.housingTypes }
  if (scope === 'py') return withRange(filter, 'PY', PY_FULL)
  return { ...filter, dealKinds: DEFAULT_FILTER.dealKinds, ranges: { ...fullRanges(), PY: filter.ranges.PY } }
}
const CHANGED: Record<Scope, (filter: MapFilter) => boolean> = {
  all: (filter) => housingChanged(filter) || pyNarrowed(filter) || dealChanged(filter),
  deal: dealChanged,
  housing: housingChanged,
  py: pyNarrowed,
}
/** 창 아래의 초기화 단추와, 폰 폭에서는 적용 단추 */
function Foot({ filter, onChange, scope, onApply }: SectionProps & { scope: Scope; onApply?: () => void }) {
  return (
    <div className="f-foot">
      <button className="f-reset" disabled={!CHANGED[scope](filter)} onClick={() => onChange(reset(filter, scope))}>
        ↺ 초기화
      </button>
      {onApply && (
        <button className="f-done" onClick={onApply}>
          적용
        </button>
      )}
    </div>
  )
}

function FilterIcon() {
  return (
    <svg width="20" height="20" viewBox="0 0 20 20" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" aria-hidden="true">
      <path d="M3 6h8M15 6h2M3 14h2M9 14h8" />
      <circle cx="13" cy="6" r="2" />
      <circle cx="7" cy="14" r="2" />
    </svg>
  )
}
/** 전체 필터 단추. 바꾼 필터의 수를 귀퉁이에 적는다 */
function AllButton({ filter, onClick }: { filter: MapFilter; onClick: (e: React.MouseEvent) => void }) {
  const count = changedCount(filter)
  return (
    <button className="chip all" aria-label="전체 필터" onClick={onClick}>
      <FilterIcon />
      {count > 0 && <em>{count}</em>}
    </button>
  )
}

interface Props {
  filter: MapFilter
  onChange: (filter: MapFilter) => void
}

/**
 * 지도 위의 필터: 거래 유형(여러 개)과 유형마다의 가격 범위, 주거 형태(여러 개), 평수 범위.
 * 넓은 화면에서는 필터마다 단추가 있고 고르는 즉시 지도에 반영된다. 폰 폭에서는 단추 하나로 접고 아래 시트에서 고른 뒤 "적용"을 눌러야 반영된다
 */
export function MapFilters(props: Props) {
  return useIsMobile() ? <FilterSheet {...props} /> : <FilterChips {...props} />
}

/** 폰 폭의 필터: 단추 하나를 누르면 시트가 올라온다. "적용"을 누르지 않고 닫으면 고르던 것을 버린다 */
function FilterSheet({ filter, onChange }: Props) {
  /** 시트에서 고르는 중인 값. 시트가 닫혀 있으면 null */
  const [draft, setDraft] = useState<MapFilter | null>(null)
  return (
    <>
      <AllButton filter={filter} onClick={() => setDraft(filter)} />
      {draft && (
        <BottomSheet dim onClose={() => setDraft(null)}>
          <div className="sheet-title">필터</div>
          <DealSection filter={draft} onChange={setDraft} />
          <HousingSection filter={draft} onChange={setDraft} />
          <PySection filter={draft} onChange={setDraft} />
          <Foot
            filter={draft}
            onChange={setDraft}
            scope="all"
            onApply={() => {
              onChange(draft)
              setDraft(null)
            }}
          />
        </BottomSheet>
      )}
    </>
  )
}

/** 넓은 화면의 필터: 전체 필터 단추와 필터마다의 단추가 있고, 누르면 그 아래에 고르는 창이 뜬다 */
function FilterChips({ filter, onChange }: Props) {
  const [open, setOpen] = useState<Scope | null>(null)

  // 필터 창은 바깥을 누르거나 Esc 를 누르면 닫는다
  useEffect(() => {
    if (!open) return
    const close = () => setOpen(null)
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') close()
    }
    document.addEventListener('click', close)
    document.addEventListener('keydown', onKey)
    return () => {
      document.removeEventListener('click', close)
      document.removeEventListener('keydown', onKey)
    }
  }, [open])

  const toggle = (scope: Scope) => (e: React.MouseEvent) => {
    e.stopPropagation()
    setOpen(open === scope ? null : scope)
  }
  /** 단추 아래에 뜨는 창. 무엇을 고르는 창인지는 안의 제목으로 알린다 */
  const pop = (scope: Scope, className: string, children: React.ReactNode) =>
    open === scope && (
      <div className={`pop card ${className}`} onClick={(e) => e.stopPropagation()}>
        {children}
        <Foot filter={filter} onChange={onChange} scope={scope} />
      </div>
    )
  const housing = HOUSING.filter((h) => filter.housingTypes.includes(h.value))
  const section = { filter, onChange }

  return (
    <div className="filters">
      <div className="filter">
        <AllButton filter={filter} onClick={toggle('all')} />
        {pop(
          'all',
          'wide',
          <>
            <div className="f-head">
              필터
              <button aria-label="닫기" onClick={() => setOpen(null)}>
                ✕
              </button>
            </div>
            <DealSection {...section} />
            <HousingSection {...section} />
            <PySection {...section} />
          </>,
        )}
      </div>
      <div className="filter">
        <button className={`chip${dealKindsChanged(filter) || narrowedPrices(filter).length ? ' on' : ''}`} onClick={toggle('deal')}>
          <span>{dealChipText(filter)}</span>
          <i>▾</i>
        </button>
        {pop('deal', '', <DealSection {...section} />)}
      </div>
      <div className="filter">
        <button className={`chip${housingChanged(filter) ? ' on' : ''}`} onClick={toggle('housing')}>
          {/* 하나면 그 이름, 여럿이면 첫 이름과 나머지 개수 (아파트 외 1) */}
          {housing.length > 1 ? `${housing[0].label} 외 ${housing.length - 1}` : housing[0].label}
          <i>▾</i>
        </button>
        {pop('housing', 'fit', <HousingSection {...section} />)}
      </div>
      <div className="filter">
        <button className={`chip${pyNarrowed(filter) ? ' on' : ''}`} onClick={toggle('py')}>
          <span>{pyNarrowed(filter) ? rangeText('PY', filter.ranges.PY) : '평수'}</span>
          <i>▾</i>
        </button>
        {pop('py', '', <PySection {...section} />)}
      </div>
    </div>
  )
}
