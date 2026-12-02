package com.museum.exhibit.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * 借展合同中关于展柜照度的约定。{@code agreedLux} 为合同约定照度上限
 * （纸本书画/织绣类通常为 50 lx），{@code tolerancePercent} 为核对容差。
 */
public record LoanContract(
        String id,
        String exhibitionId,
        String externalVenue,
        BigDecimal agreedLux,
        BigDecimal tolerancePercent,
        LocalDate startDate,
        LocalDate endDate,
        List<String> subjectIds
) {
    public LoanContract {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("合同 id 不能为空");
        }
        if (agreedLux == null || agreedLux.signum() <= 0) {
            throw new IllegalArgumentException("合同约定照度必须为正数");
        }
        if (tolerancePercent == null || tolerancePercent.signum() < 0) {
            throw new IllegalArgumentException("容差百分比不能为负");
        }
        subjectIds = subjectIds == null ? List.of() : List.copyOf(subjectIds);
    }

    /** 按合同自身容差计算的允许照度上限。 */
    public BigDecimal allowedLimit() {
        BigDecimal factor = BigDecimal.ONE.add(
                tolerancePercent.divide(BigDecimal.valueOf(100), 6, java.math.RoundingMode.HALF_UP));
        return agreedLux.multiply(factor);
    }
}
