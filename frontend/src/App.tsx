import { Link, Navigate, NavLink, Route, Routes, useMatch } from 'react-router-dom'
import { USE_MOCK } from './api/client'
import { BuildingDetailPage } from './pages/BuildingDetailPage'
import { BuildingListPage } from './pages/BuildingListPage'
import { MapPage } from './pages/MapPage'

export default function App() {
  // 지도 메인 화면은 머리말·꼬리말 없이 화면 전체를 쓴다
  const isMap = useMatch('/') != null
  if (isMap) return <MapPage />

  return (
    <div className="app">
      <header className="app-header">
        <Link to="/" className="app-title">
          강남구 아파트 실거래가
        </Link>
        <nav className="app-nav">
          <NavLink to="/" end>
            지도
          </NavLink>
          <NavLink to="/buildings" end>
            단지 목록
          </NavLink>
        </nav>
      </header>

      {USE_MOCK && (
        <p className="notice" role="note">
          지금 보이는 단지와 거래는 화면 확인용 예시 데이터이며, 실제 거래가 아닙니다.
        </p>
      )}

      <main className="app-main">
        <Routes>
          <Route path="/map" element={<Navigate to="/" replace />} />
          <Route path="/buildings" element={<BuildingListPage />} />
          <Route path="/buildings/:id" element={<BuildingDetailPage />} />
          <Route path="*" element={<p className="state">페이지를 찾을 수 없습니다.</p>} />
        </Routes>
      </main>

      <footer className="app-footer">출처: 국토교통부, 한국부동산원</footer>
    </div>
  )
}
