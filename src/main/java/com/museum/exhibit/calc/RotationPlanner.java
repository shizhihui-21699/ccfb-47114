package com.museum.exhibit.calc;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 册页轮流翻页的开放时长分配。
 *
 * <p>同一套册页在一场展出中轮流翻页时，总开放小时按各开页均分（或按给定权重），
 * 分配结果用于为每一开生成独立的受光段，实现“各页分别计量”。</p>
 */
public final class RotationPlanner {

    private static final int SCALE = 6;

    /**
     * 将总开放小时平均分配给各开页。采用高精度均分后把舍入残差补到第一页，
     * 保证各页小时数之和严格等于 {@code totalOpenHours}。
     *
     * @return 保持入参顺序的 leafId → 开放小时 映射
     */
    public Map<String, BigDecimal> equalAllocation(BigDecimal totalOpenHours, List<String> leafIds) {
        if (totalOpenHours == null || totalOpenHours.signum() < 0) {
            throw new IllegalArgumentException("总开放小时不能为负或空");
        }
        if (leafIds == null || leafIds.isEmpty()) {
            throw new IllegalArgumentException("册页页列表不能为空");
        }
        if (leafIds.stream().anyMatch(id -> id == null || id.isBlank())) {
            throw new IllegalArgumentException("页 id 不能为空");
        }
        if (leafIds.stream().distinct().count() != leafIds.size()) {
            throw new IllegalArgumentException("页 id 不能重复");
        }

        int n = leafIds.size();
        BigDecimal each = totalOpenHours.divide(BigDecimal.valueOf(n), SCALE, RoundingMode.HALF_UP);
        Map<String, BigDecimal> result = new LinkedHashMap<>();
        BigDecimal assigned = BigDecimal.ZERO;
        for (int i = 0; i < n; i++) {
            String id = leafIds.get(i);
            if (i == n - 1) {
                // 最后一页兜底，确保总和精确
                result.put(id, totalOpenHours.subtract(assigned));
            } else {
                result.put(id, each);
                assigned = assigned.add(each);
            }
        }
        return result;
    }

    /**
     * 按权重分配总开放小时（例如重点页多展、其余页轮转）。权重为正即可，无需归一。
     */
    public Map<String, BigDecimal> weightedAllocation(BigDecimal totalOpenHours,
                                                      Map<String, BigDecimal> weightsByLeafId) {
        if (totalOpenHours == null || totalOpenHours.signum() < 0) {
            throw new IllegalArgumentException("总开放小时不能为负或空");
        }
        if (weightsByLeafId == null || weightsByLeafId.isEmpty()) {
            throw new IllegalArgumentException("权重不能为空");
        }
        BigDecimal weightSum = weightsByLeafId.values().stream()
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        if (weightSum.signum() <= 0) {
            throw new IllegalArgumentException("权重之和必须为正");
        }
        Map<String, BigDecimal> result = new LinkedHashMap<>();
        BigDecimal assigned = BigDecimal.ZERO;
        int index = 0;
        int size = weightsByLeafId.size();
        for (Map.Entry<String, BigDecimal> e : weightsByLeafId.entrySet()) {
            index++;
            if (index == size) {
                result.put(e.getKey(), totalOpenHours.subtract(assigned));
            } else {
                BigDecimal hours = totalOpenHours.multiply(e.getValue())
                        .divide(weightSum, SCALE, RoundingMode.HALF_UP);
                result.put(e.getKey(), hours);
                assigned = assigned.add(hours);
            }
        }
        return result;
    }
}
