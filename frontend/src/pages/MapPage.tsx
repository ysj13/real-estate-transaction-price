import { useQuery } from '@tanstack/react-query'
import L from 'leaflet'
import 'leaflet/dist/leaflet.css'
import { useMemo } from 'react'
import { MapContainer, Marker, Popup, TileLayer } from 'react-leaflet'
import { Link } from 'react-router-dom'
import { fetchMapMarkers } from '../api/client'
import { formatAmount, formatAmountShort, formatArea, formatDate } from '../format'
import type { MapMarker } from '../types'

/** 처음 보여 줄 위치: 강남구 가운데쯤 */
const GANGNAM_CENTER: [number, number] = [37.4959, 127.0664]

function escapeHtml(text: string): string {
  return text.replace(/[&<>"']/g, (c) => `&#${c.charCodeAt(0)};`)
}

/** 마커 모양. 최근 거래가가 있으면 가격, 없으면 '거래 없음'을 보여 준다. */
function createIcon(marker: MapMarker): L.DivIcon {
  const price = marker.latestDealAmount == null ? '거래 없음' : formatAmountShort(marker.latestDealAmount)
  const empty = marker.latestDealAmount == null ? ' map-marker--empty' : ''
  return L.divIcon({
    className: '',
    html: `<div class="map-marker${empty}"><span class="map-marker__price">${escapeHtml(price)}</span></div>`,
    iconSize: undefined,
    iconAnchor: [0, 0],
  })
}

export function MapPage() {
  const { data, isPending, isError } = useQuery({ queryKey: ['map-markers'], queryFn: fetchMapMarkers })
  const icons = useMemo(() => new Map((data ?? []).map((m) => [m.id, createIcon(m)])), [data])

  return (
    <section className="map-page">
      <p className="map-status">
        {isPending && '단지 위치를 불러오는 중입니다.'}
        {isError && '단지 위치를 불러오지 못했습니다.'}
        {data && `강남구 단지 ${data.length.toLocaleString('ko-KR')}곳 · 마커의 가격은 가장 최근 거래가입니다.`}
      </p>
      <MapContainer center={GANGNAM_CENTER} zoom={14} className="map-container">
        <TileLayer
          attribution='&copy; <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a> contributors'
          url="https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png"
        />
        {data?.map((marker) => (
          <Marker key={marker.id} position={[marker.latitude, marker.longitude]} icon={icons.get(marker.id)}>
            <Popup>
              <strong>{marker.name}</strong>
              <br />
              {marker.umdNm}
              <br />
              {marker.latestDealAmount != null && marker.latestDealDate && marker.latestDealArea != null ? (
                <>
                  {formatAmount(marker.latestDealAmount)} · {formatArea(marker.latestDealArea)} ·{' '}
                  {formatDate(marker.latestDealDate)}
                </>
              ) : (
                '최근 거래 없음'
              )}
              <br />
              <Link to={`/buildings/${marker.id}`}>단지 상세 보기</Link>
            </Popup>
          </Marker>
        ))}
      </MapContainer>
    </section>
  )
}
