package com.realestate.transaction.register;

import com.realestate.transaction.register.RegisterRows.Recap;
import com.realestate.transaction.register.RegisterRows.Title;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * 한 대지(PNU)의 총괄표제부와 표제부를 모아 단지 기본정보 하나로 만든 값. 대장에 값이 없는 항목은 null.
 *
 * @param householdCount 세대수
 * @param dongCount      세대가 있는 동 수
 * @param parkingCount   주차대수
 * @param coverageRatio  건폐율 %
 * @param floorAreaRatio 용적률 %
 * @param approvedDate   사용승인일
 */
record RegisterSummary(Integer householdCount, Integer dongCount, Integer parkingCount,
                       BigDecimal coverageRatio, BigDecimal floorAreaRatio, LocalDate approvedDate) {

    private static final BigDecimal MAX_COVERAGE_RATIO = new BigDecimal("100");
    private static final BigDecimal MAX_FLOOR_AREA_RATIO = new BigDecimal("1500");
    private static final int MAX_PARKING_PER_HOUSEHOLD = 5;

    /**
     * 단지 전체 값이 적힌 총괄표제부를 먼저 쓰고, 없거나 0 이면 동별 표제부로 채운다.
     * <ul>
     *   <li>세대수: 총괄표제부. 없으면 표제부의 동별 세대수 합.</li>
     *   <li>동 수: 세대가 있는 표제부 줄의 동 이름 수 (이름이 없는 줄은 하나씩 센다). 표제부에 없으면 총괄표제부의 주건축물 수.</li>
     *   <li>주차대수: 총괄표제부. 없으면 표제부에서 구한다. 동마다 단지 전체 값이 똑같이 적힌 단지가 있어서,
     *       0 이 아닌 값이 모두 같으면 그 값 하나를 쓰고 다르면 더한다.</li>
     *   <li>건폐율·용적률: 총괄표제부. 없으면 표제부에서 가장 큰 값 (동마다 단지 값이 반복해 적힌다).</li>
     *   <li>사용승인일: 총괄표제부. 없으면 세대가 있는 동 중 가장 이른 날.</li>
     * </ul>
     * 대장에 잘못 적힌 값이 섞여 있어서, 있을 수 없는 값은 비운다: 100% 를 넘는 건폐율, 1,500% 를 넘는 용적률,
     * 세대당 5대를 넘는 주차대수(면적이나 주변 단지 합계가 적힌 경우), 오늘보다 뒤인 사용승인일.
     *
     * @param recaps 이 대지의 총괄표제부 줄. 여러 줄이면 세대수가 가장 많은 줄을 쓴다
     * @param titles 이 대지의 표제부 줄
     */
    static RegisterSummary of(List<Recap> recaps, List<Title> titles) {
        Recap recap = recaps.stream().max(Comparator.comparingInt(Recap::householdCount)).orElse(null);
        List<Title> dongs = titles.stream().filter(title -> title.householdCount() > 0).toList();

        Integer households = positive(recap == null ? 0 : recap.householdCount());
        if (households == null) {
            households = positive(dongs.stream().mapToInt(Title::householdCount).sum());
        }

        long named = dongs.stream().map(Title::dongName).filter(name -> !name.isEmpty()).distinct().count();
        long unnamed = dongs.stream().filter(title -> title.dongName().isEmpty()).count();
        Integer dongCount = positive((int) (named + unnamed));
        if (dongCount == null) {
            dongCount = positive(recap == null ? 0 : recap.mainBuildings());
        }

        Integer parking = positive(recap == null ? 0 : recap.parkingCount());
        if (parking == null) {
            List<Integer> counts = titles.stream().map(Title::parkingCount).filter(count -> count > 0).toList();
            boolean repeated = counts.stream().distinct().count() == 1;
            parking = positive(repeated ? counts.getFirst() : counts.stream().mapToInt(Integer::intValue).sum());
        }

        BigDecimal coverage = recap != null && recap.coverageRatio() != null ? recap.coverageRatio()
                : titles.stream().map(Title::coverageRatio).filter(Objects::nonNull).max(Comparator.naturalOrder()).orElse(null);
        BigDecimal floorArea = recap != null && recap.floorAreaRatio() != null ? recap.floorAreaRatio()
                : titles.stream().map(Title::floorAreaRatio).filter(Objects::nonNull).max(Comparator.naturalOrder()).orElse(null);
        LocalDate approved = recap != null && recap.approvedDate() != null ? recap.approvedDate()
                : dongs.stream().map(Title::approvedDate).filter(Objects::nonNull).min(Comparator.naturalOrder()).orElse(null);

        if (coverage != null && coverage.compareTo(MAX_COVERAGE_RATIO) > 0) {
            coverage = null;
        }
        if (floorArea != null && floorArea.compareTo(MAX_FLOOR_AREA_RATIO) > 0) {
            floorArea = null;
        }
        if (parking != null && households != null && parking > (long) households * MAX_PARKING_PER_HOUSEHOLD) {
            parking = null;
        }
        if (approved != null && approved.isAfter(LocalDate.now())) {
            approved = null;
        }
        return new RegisterSummary(households, dongCount, parking, coverage, floorArea, approved);
    }

    /** 채울 값이 하나도 없으면 true. */
    boolean isEmpty() {
        return householdCount == null && dongCount == null && parkingCount == null
                && coverageRatio == null && floorAreaRatio == null && approvedDate == null;
    }

    private static Integer positive(int value) {
        return value > 0 ? value : null;
    }
}
