package com.realestate.transaction.region;

import java.time.LocalDate;

/**
 * 법정동 파일의 한 줄. 칸 이름은 legal_dong 테이블과 같다. 파일에 비어 있는 칸은 null 이다.
 *
 * @param sigunguCode   법정동코드의 앞 5자리
 * @param legalDongCode 법정동코드의 뒤 5자리
 */
record LegalDongRow(String sigunguCode, String legalDongCode, String sidoName, String sigunguName, String eupMyeonDongName,
                    String riName, Integer sequenceNumber, LocalDate createdDate) {
}
