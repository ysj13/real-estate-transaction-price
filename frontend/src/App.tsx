import { Navigate, Route, Routes } from 'react-router-dom'
import { MapPage } from './pages/MapPage'

/**
 * 화면은 지도 하나다. 고른 단지는 주소의 경로로 들고 다닌다 (/buildings/346833?area=84.12).
 * 단지를 고르거나 닫아도 지도가 다시 만들어지지 않게, 단지가 없는 주소와 있는 주소를 한 경로로 받는다.
 */
export default function App() {
  return (
    <Routes>
      <Route path="/buildings?/:buildingId?" element={<MapPage />} />
      <Route path="*" element={<Navigate to="/" replace />} />
    </Routes>
  )
}
