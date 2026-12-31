/** 창과 그 창을 여닫는 단추를 잇는 이름 */
const POPOVER_ID = 'data-sources'

interface Source {
  /** 화면에서 이 자료로 보여 주는 것 */
  shows: string
  /** 제공 기관이 붙인 자료 이름 */
  name: string
  url: string
  /** 제공 기관과, 받은 곳이 따로 있으면 그 이름 */
  provider: string
  /** 저작자표시(CC BY) 조건으로 받은 자료를 어떻게 바꿔 썼는지. 이 조건의 자료는 라이선스 링크와 바꾼 사실을 같이 적어야 한다. 조건 없이 받은 자료에는 없다 */
  adapted?: string
}

/** 화면에 나오는 자료의 출처. 쓰는 자료를 더하거나 빼면 같이 고친다 */
const SOURCES: Source[] = [
  { shows: '실거래가', name: '아파트 매매 실거래가 상세 자료 외 5종', url: 'https://www.data.go.kr/data/15126468/openapi.do', provider: '국토교통부 (공공데이터포털)' },
  { shows: '단지 정보', name: '건축물대장', url: 'https://www.hub.go.kr/portal/opn/lps/idx-lgcpt-pvsn-srvc-list.do', provider: '국토교통부 (건축HUB)' },
  {
    shows: '단지 위치와 경계',
    name: '연속지적도형정보',
    url: 'https://www.vworld.kr/dtmk/dtmk_ntads_s002.do?svcCde=NA&dsId=23',
    provider: '국토교통부 (브이월드)',
    adapted: '단지에 속한 필지를 합치고 그 중심을 위치로 씀',
  },
  {
    shows: '단지에 속한 필지',
    name: '공동주택가격정보',
    url: 'https://www.vworld.kr/dtmk/dtmk_ntads_s002.do?svcCde=NA&dsId=8',
    provider: '국토교통부 (브이월드)',
    adapted: '같은 단지의 필지를 묶는 데 씀',
  },
  { shows: '건물 이름', name: '도로명주소 건물DB', url: 'https://business.juso.go.kr/jst/jstAddressDetailsSearch', provider: '행정안전부 (주소기반산업지원서비스)' },
  { shows: '지하철역', name: '전국도시철도역사정보표준데이터', url: 'https://www.data.go.kr/data/15013205/standard.do', provider: '국가철도공단 (공공데이터포털)' },
]

/** 자료 출처 창을 여는 글자 단추. 지도 아래쪽과 단지 패널 끝에 둔다 */
export function DataSourcesButton() {
  return (
    <button className="sources-btn" popoverTarget={POPOVER_ID}>
      자료 출처
    </button>
  )
}

/**
 * 자료 출처 창. 넓은 화면에서는 가운데에, 폰 폭에서는 아래에 뜬다 (모양은 MapPage.css 가 바꾼다).
 * 브라우저의 popover 라서 바깥을 누르거나 Esc 를 누르면 스스로 닫히고, 어디에서 열어도 맨 위에 뜬다
 */
export function DataSources() {
  return (
    <div className="sources" id={POPOVER_ID} popover="auto" role="dialog" aria-label="자료 출처">
      <div className="sources-head">
        자료 출처
        <button className="close" aria-label="닫기" popoverTarget={POPOVER_ID} popoverTargetAction="hide">
          <svg width="12" height="12" viewBox="0 0 12 12" aria-hidden="true">
            <path d="M1.5 1.5l9 9M10.5 1.5l-9 9" stroke="currentColor" strokeWidth="1.6" strokeLinecap="round" />
          </svg>
        </button>
      </div>
      <dl>
        {SOURCES.map((source) => (
          <div key={source.name}>
            <dt>{source.shows}</dt>
            <dd>
              <a href={source.url} target="_blank" rel="noreferrer">
                {source.name}
              </a>
              <small>{source.provider}</small>
              {source.adapted && (
                <small>
                  <a href="https://creativecommons.org/licenses/by/2.0/kr/" target="_blank" rel="license noreferrer">
                    CC BY 2.0 KR
                  </a>{' '}
                  · {source.adapted}
                </small>
              )}
            </dd>
          </div>
        ))}
      </dl>
    </div>
  )
}
