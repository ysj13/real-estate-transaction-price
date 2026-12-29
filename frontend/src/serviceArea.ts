/**
 * 지도를 움직일 수 있는 범위(도). 자료가 있는 수도권(서울·경기·인천)의 건물이 모두 들어가고 둘레에 0.1도 남짓 남긴다 (서쪽 끝은 백령도).
 * 다른 지역을 수집하면 같이 넓힌다.
 */
const SERVICE_AREA = { south: 36.8, west: 124.5, north: 38.3, east: 127.9 }

export const serviceAreaBounds = () => new naver.maps.LatLngBounds(new naver.maps.LatLng(SERVICE_AREA.south, SERVICE_AREA.west), new naver.maps.LatLng(SERVICE_AREA.north, SERVICE_AREA.east))

export const isInServiceArea = (latitude: number, longitude: number) =>
  latitude >= SERVICE_AREA.south && latitude <= SERVICE_AREA.north && longitude >= SERVICE_AREA.west && longitude <= SERVICE_AREA.east
