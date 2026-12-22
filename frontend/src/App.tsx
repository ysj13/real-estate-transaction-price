import { Navigate, Route, Routes } from 'react-router-dom'
import { MapPage } from './pages/MapPage'

/** 화면은 지도 하나다. 고른 단지와 지도 위치는 주소의 쿼리로 들고 다닌다. */
export default function App() {
  return (
    <Routes>
      <Route path="/" element={<MapPage />} />
      <Route path="*" element={<Navigate to="/" replace />} />
    </Routes>
  )
}
