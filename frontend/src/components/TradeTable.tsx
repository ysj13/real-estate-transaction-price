import { formatAmount, formatArea, formatDate } from '../format'
import type { Trade } from '../types'

export function TradeTable({ trades }: { trades: Trade[] }) {
  if (trades.length === 0) return <p className="state">거래 내역이 없습니다.</p>

  return (
    <div className="table-wrap">
      <table className="trade-table">
        <thead>
          <tr>
            <th scope="col">계약일</th>
            <th scope="col">전용면적</th>
            <th scope="col" className="num">
              층
            </th>
            <th scope="col" className="num">
              거래금액
            </th>
          </tr>
        </thead>
        <tbody>
          {trades.map((trade) => (
            <tr key={trade.id} className={trade.isCanceled ? 'canceled' : undefined}>
              <td>{formatDate(trade.dealDate)}</td>
              <td>{formatArea(trade.exclusiveArea)}</td>
              <td className="num">{trade.floor ?? '-'}</td>
              <td className="num">
                <span className="amount">{formatAmount(trade.dealAmount)}</span>
                {trade.isCanceled && <span className="badge">해제</span>}
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}
