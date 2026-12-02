package com.museum.exhibit.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * 外馆报送照度与借展合同约定的核对结果。
 *
 * <p>逐条读数与 {@code 合同约定值 ×(1+容差)} 比较：任一读数超限即
 * {@code withinContract=false}，并给出越限明细与偏差百分比。</p>
 */
public record ContractCheckResult(
        String contractId,
        String reportId,
        boolean withinContract,
        BigDecimal agreedLux,
        BigDecimal tolerancePercent,
        BigDecimal allowedLimit,
        BigDecimal maxReportedLux,
        BigDecimal averageReportedLux,
        List<ReadingCheck> readings,
        List<String> violations,
        LocalDate checkedAt
) {
    public BigDecimal maxDeviationPercent() {
        if (agreedLux == null || agreedLux.signum() == 0) {
            return BigDecimal.ZERO;
        }
        return maxReportedLux.subtract(agreedLux)
                .multiply(BigDecimal.valueOf(100))
                .divide(agreedLux, 2, java.math.RoundingMode.HALF_UP);
    }
}
