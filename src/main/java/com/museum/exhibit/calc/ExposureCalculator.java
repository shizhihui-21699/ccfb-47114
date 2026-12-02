package com.museum.exhibit.calc;

import com.museum.exhibit.domain.ExposureSegment;

import java.math.BigDecimal;
import java.util.Collection;

/**
 * 曝光量计算：受光量（lux·h）= 展柜照度（lx）× 开放小时（h）。
 * 纯函数、无状态，便于独立测试。
 */
public final class ExposureCalculator {

    public BigDecimal dose(ExposureSegment segment) {
        return segment.doseLuxHours();
    }

    /** 多段受光量求和（单位均为 lx·h）。 */
    public BigDecimal totalDose(Collection<ExposureSegment> segments) {
        BigDecimal sum = BigDecimal.ZERO;
        for (ExposureSegment s : segments) {
            sum = sum.add(s.doseLuxHours());
        }
        return sum;
    }

    /** 照度 × 小时 的显式计算，供命令映射与测试复用。 */
    public BigDecimal luxHours(BigDecimal lux, BigDecimal openHours) {
        if (lux == null || openHours == null) {
            throw new IllegalArgumentException("lux 与 openHours 不能为空");
        }
        return lux.multiply(openHours);
    }
}
