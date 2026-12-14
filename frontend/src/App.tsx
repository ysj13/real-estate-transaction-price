import { Link, Route, Routes } from 'react-router-dom'
import { USE_MOCK } from './api/client'
import { ComplexDetailPage } from './pages/ComplexDetailPage'
import { ComplexListPage } from './pages/ComplexListPage'

export default function App() {
  return (
    <div className="app">
      <header className="app-header">
        <Link to="/" className="app-title">
          자곡동 아파트 실거래가
        </Link>
      </header>

      {USE_MOCK && (
        <p className="notice" role="note">
          지금 보이는 단지와 거래는 화면 확인용 예시 데이터이며, 실제 거래가 아닙니다.
        </p>
      )}

      <main className="app-main">
        <Routes>
          <Route path="/" element={<ComplexListPage />} />
          <Route path="/complexes/:id" element={<ComplexDetailPage />} />
          <Route path="*" element={<p className="state">페이지를 찾을 수 없습니다.</p>} />
        </Routes>
      </main>

      <footer className="app-footer">출처: 국토교통부, 한국부동산원</footer>
    </div>
  )
}
