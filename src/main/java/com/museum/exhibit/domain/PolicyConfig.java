package com.museum.exhibit.domain;

import java.math.BigDecimal;

/**
 * 馆内光照与休养管理策略（可按馆规配置）。
 *
 * @param warningRatio                 提前预警阈值占年度上限的比例（默认 0.80，即用到 80% 预警）
 * @param contractTolerancePercent     外馆报送照度与借展合同约定值的核对容差（百分比，默认 0 即严格核对）
 * @param restYearsAfterOverLimit      超限文物入库后必须休息的完整年限（默认 3 年；书画/织绣行业常见 2~3 年）
 * @param blockPlanningWhenProjectedOverCap 排展时若预计年度累计将超过上限是否硬阻断
 */
public record PolicyConfig(
        BigDecimal warningRatio,
        BigDecimal contractTolerancePercent,
        int restYearsAfterOverLimit,
        boolean blockPlanningWhenProjectedOverCap
) {
    public static final BigDecimal DEFAULT_WARNING_RATIO = new BigDecimal("0.80");
    public static final BigDecimal DEFAULT_TOLERANCE_PERCENT = BigDecimal.ZERO;
    public static final int DEFAULT_REST_YEARS = 3;

    public PolicyConfig {
        if (warningRatio == null || warningRatio.signum() <= 0
                || warningRatio.compareTo(BigDecimal.ONE) > 0) {
            throw new IllegalArgumentException("warningRatio 必须在 (0,1] 之间");
        }
        if (contractTolerancePercent == null || contractTolerancePercent.signum() < 0) {
            throw new IllegalArgumentException("contractTolerancePercent 不能为负");
        }
        if (restYearsAfterOverLimit < 0) {
            throw new IllegalArgumentException("restYearsAfterOverLimit 不能为负");
        }
    }

    /** 博物馆常用默认策略：80% 预警、合同严格核对、超限休养 3 年、超上限排展硬阻断。 */
    public static PolicyConfig defaults() {
        return new PolicyConfig(DEFAULT_WARNING_RATIO, DEFAULT_TOLERANCE_PERCENT,
                DEFAULT_REST_YEARS, true);
    }

    /** 预警绝对阈值 = 年度上限 × 预警比例。 */
    public BigDecimal warningThreshold(BigDecimal annualLimit) {
        return annualLimit.multiply(warningRatio);
    }

    /** 合同约定照度加上容差后的允许上限（lx）。 */
    public BigDecimal contractAllowedLimit(BigDecimal agreedLux) {
        BigDecimal factor = BigDecimal.ONE.add(
                contractTolerancePercent.divide(BigDecimal.valueOf(100), 6, java.math.RoundingMode.HALF_UP));
        return agreedLux.multiply(factor);
    }
}
