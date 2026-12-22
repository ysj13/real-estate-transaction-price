package com.realestate.transaction.register;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * 호별 면적을 전용면적이 같은 것끼리 모아 평형별 세대수와 공급면적을 만든다.
 * <ul>
 *   <li>전용면적은 소수 둘째 자리로 반올림해 같은 값끼리 한 평형으로 본다.</li>
 *   <li>전용면적이 5㎡ 미만이거나 400㎡ 를 넘는 호는 세지 않는다. 대장에 건물 한 동이나 부대시설이 주택 한 호처럼 적힌 줄이다.</li>
 *   <li>공급면적은 그 평형의 세대들에서 가장 흔한 (전용 + 주거공용) 값이다.</li>
 *   <li>공급면적이 전용의 1.05배 ~ 1.8배를 벗어나면 주거공용을 제대로 가려내지 못한 것으로 보고 비운다.</li>
 * </ul>
 */
final class AreaTypeSummary {

    /** 주택 한 호로 볼 수 있는 전용면적 범위 ㎡. 수도권 5년 실거래는 9.41 ~ 317.36 이다 */
    private static final double MIN_EXCLUSIVE_AREA = 5;
    private static final double MAX_EXCLUSIVE_AREA = 400;
    private static final double MIN_SUPPLY_RATIO = 1.05;
    private static final double MAX_SUPPLY_RATIO = 1.8;

    private AreaTypeSummary() {
    }

    /**
     * @param exclusiveArea  전용면적 ㎡
     * @param supplyArea     공급면적 ㎡. 알 수 없으면 null
     * @param householdCount 세대 수
     */
    record AreaType(BigDecimal exclusiveArea, BigDecimal supplyArea, int householdCount) {
    }

    /**
     * @param units 호마다 [전용면적 합, 주거공용면적 합]. 전용면적이 0 인 호(주택이 아닌 호)와 범위 밖인 호는 세지 않는다
     * @return 전용면적이 작은 순
     */
    static List<AreaType> of(Collection<double[]> units) {
        Map<BigDecimal, Map<BigDecimal, Integer>> supplyCounts = new TreeMap<>();
        Map<BigDecimal, Integer> households = new HashMap<>();
        for (double[] unit : units) {
            if (unit[0] < MIN_EXCLUSIVE_AREA || unit[0] > MAX_EXCLUSIVE_AREA) {
                continue;
            }
            BigDecimal exclusive = round(unit[0]);
            households.merge(exclusive, 1, Integer::sum);
            Map<BigDecimal, Integer> supplies = supplyCounts.computeIfAbsent(exclusive, key -> new HashMap<>());
            if (unit[1] > 0) {
                supplies.merge(round(unit[0] + unit[1]), 1, Integer::sum);
            }
        }
        List<AreaType> types = new ArrayList<>();
        supplyCounts.forEach((exclusive, supplies) -> {
            BigDecimal supply = supplies.entrySet().stream()
                    .max(Map.Entry.<BigDecimal, Integer>comparingByValue().thenComparing(Map.Entry.comparingByKey()))
                    .map(Map.Entry::getKey)
                    .filter(value -> plausible(exclusive, value))
                    .orElse(null);
            types.add(new AreaType(exclusive, supply, households.get(exclusive)));
        });
        return types;
    }

    private static boolean plausible(BigDecimal exclusive, BigDecimal supply) {
        double ratio = supply.doubleValue() / exclusive.doubleValue();
        return ratio >= MIN_SUPPLY_RATIO && ratio <= MAX_SUPPLY_RATIO;
    }

    private static BigDecimal round(double value) {
        return BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP);
    }
}
