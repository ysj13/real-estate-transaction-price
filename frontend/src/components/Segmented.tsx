import type { CSSProperties } from 'react'

interface Props<T> {
  /** 고를 값과 단추에 적을 글 */
  options: readonly (readonly [T, string])[]
  value: T
  onChange: (value: T) => void
  /** 볼 것이 없는 값들. 흐리게 적는다. 누를 수는 있다 */
  none?: readonly T[]
  /** 쓰이는 자리마다 다른 모양 (MapPage.css 의 .types, .periods) */
  className: string
}

/**
 * 여럿 중 하나를 고르는 단추 줄. 고른 자리의 흰 알약이 새로 고른 자리로 미끄러져 간다.
 * 알약은 단추 폭이 모두 같다고 보고 몇 번째인지(--i)와 몇 개인지(--n)로 자리를 잡는다 (MapPage.css 의 .seg)
 */
export function Segmented<T extends string | number>({ options, value, onChange, none, className }: Props<T>) {
  const index = options.findIndex(([option]) => option === value)
  return (
    <div className={`seg ${className}`} style={{ '--i': index, '--n': options.length } as CSSProperties}>
      {options.map(([option, label]) => (
        <button key={option} className={[option === value && 'on', none?.includes(option) && 'none'].filter(Boolean).join(' ')} onClick={() => onChange(option)}>
          {label}
        </button>
      ))}
    </div>
  )
}
