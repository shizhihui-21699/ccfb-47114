package com.museum.exhibit.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

/**
 * 外馆借展方报送的展柜照度实测报告（可为多次读数）。
 * 平均值作为该展期实际受光照度的估算用于剂量结算；最大值/逐条读数用于合同合规核对。
 */
public class ExternalIlluminanceReport {

    private final String id;
    private final String contractId;
    private final LocalDate reportedAt;
    private final List<BigDecimal> readingsLux;
    private final BigDecimal maxLux;
    private final BigDecimal minLux;
    private final BigDecimal averageLux;

    public ExternalIlluminanceReport(String id, String contractId, LocalDate reportedAt,
                                     List<BigDecimal> readingsLux) {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("报告 id 不能为空");
        }
        if (contractId == null || contractId.isBlank()) {
            throw new IllegalArgumentException("报告必须关联借展合同");
        }
        if (readingsLux == null || readingsLux.isEmpty()) {
            throw new IllegalArgumentException("照度读数不能为空");
        }
        this.id = id;
        this.contractId = contractId;
        this.reportedAt = reportedAt == null ? LocalDate.now() : reportedAt;
        this.readingsLux = List.copyOf(readingsLux);
        for (BigDecimal r : this.readingsLux) {
            Objects.requireNonNull(r, "照度读数不能为 null");
            if (r.signum() < 0) {
                throw new IllegalArgumentException("照度读数不能为负: " + r);
            }
        }
        this.maxLux = this.readingsLux.stream().max(BigDecimal::compareTo).orElseThrow();
        this.minLux = this.readingsLux.stream().min(BigDecimal::compareTo).orElseThrow();
        BigDecimal sum = this.readingsLux.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        this.averageLux = sum.divide(BigDecimal.valueOf(this.readingsLux.size()), 4, RoundingMode.HALF_UP);
    }

    public String id() {
        return id;
    }

    public String contractId() {
        return contractId;
    }

    public LocalDate reportedAt() {
        return reportedAt;
    }

    public List<BigDecimal> readingsLux() {
        return readingsLux;
    }

    public BigDecimal maxLux() {
        return maxLux;
    }

    public BigDecimal minLux() {
        return minLux;
    }

    public BigDecimal averageLux() {
        return averageLux;
    }
}
