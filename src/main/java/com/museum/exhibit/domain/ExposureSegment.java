package com.museum.exhibit.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Objects;

/**
 * 一条受光计量段：某计量对象在某日期（归属年度）以 {@code lux} 照度照射
 * {@code openHours} 个开放小时。受光量 = 照度 × 开放小时（lx·h）。
 *
 * <p>一场展览可含多条段（不同页、不同日期、不同照度）；跨年度展期按段上的
 * {@link #date()} 分别归入对应年度台账。开放小时只计观众开放时间，不是自然小时。</p>
 */
public record ExposureSegment(
        String subjectId,
        LocalDate date,
        BigDecimal lux,
        BigDecimal openHours,
        ExposureSource source
) {
    public ExposureSegment {
        Objects.requireNonNull(subjectId, "subjectId 不能为空");
        Objects.requireNonNull(date, "date 不能为空");
        Objects.requireNonNull(lux, "lux 不能为空");
        Objects.requireNonNull(openHours, "openHours 不能为空");
        if (lux.signum() < 0) {
            throw new IllegalArgumentException("照度不能为负: " + lux);
        }
        if (openHours.signum() < 0) {
            throw new IllegalArgumentException("开放小时不能为负: " + openHours);
        }
        if (source == null) {
            source = ExposureSource.RECORDED;
        }
    }

    public static ExposureSegment of(String subjectId, LocalDate date,
                                     String lux, String openHours, ExposureSource source) {
        return new ExposureSegment(subjectId, date, new BigDecimal(lux), new BigDecimal(openHours), source);
    }

    /** 本段累计受光量（lx·h），不做中间舍入。 */
    public BigDecimal doseLuxHours() {
        return lux.multiply(openHours);
    }

    /** 归属年度（按受光发生日期的日历年）。 */
    public int year() {
        return date.getYear();
    }
}
