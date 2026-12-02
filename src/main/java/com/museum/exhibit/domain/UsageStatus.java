package com.museum.exhibit.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * 某计量对象某年度的受光用量与限额状态（实时计算，不持久化）。
 */
public record UsageStatus(
        String subjectId,
        String subjectName,
        LightSensitivityGrade grade,
        int year,
        BigDecimal accumulatedLuxHours,
        BigDecimal annualLimitLuxHours,
        BigDecimal usageRatio,
        boolean capEnforced,
        boolean nearLimit,
        boolean atOrOverLimit,
        WarningLevel level
) {
    public static UsageStatus of(LightItem item, int year, BigDecimal accumulated, PolicyConfig policy) {
        BigDecimal cap = item.grade().annualLimitLuxHours();
        if (cap == null) {
            return new UsageStatus(item.id(), item.displayName(), item.grade(), year,
                    accumulated, null, null, false, false, false, WarningLevel.INFO);
        }
        BigDecimal ratio = accumulated.divide(cap, 4, RoundingMode.HALF_UP);
        boolean near = accumulated.compareTo(policy.warningThreshold(cap)) >= 0
                && accumulated.compareTo(cap) < 0;
        boolean over = accumulated.compareTo(cap) >= 0;
        WarningLevel level = over ? WarningLevel.CRITICAL
                : near ? WarningLevel.WARNING : WarningLevel.INFO;
        return new UsageStatus(item.id(), item.displayName(), item.grade(), year,
                accumulated, cap, ratio, true, near, over, level);
    }

    /** 距离上限剩余的 lx·h（不设上限时返回 null）。 */
    public BigDecimal remainingLuxHours() {
        return annualLimitLuxHours == null ? null : annualLimitLuxHours.subtract(accumulatedLuxHours);
    }

    /** 严格超过年度上限（恰好等于不算超限）。 */
    public boolean overLimit() {
        return annualLimitLuxHours != null && accumulatedLuxHours.compareTo(annualLimitLuxHours) > 0;
    }
}
