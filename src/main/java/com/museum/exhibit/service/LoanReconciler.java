package com.museum.exhibit.service;

import com.museum.exhibit.domain.ContractCheckResult;
import com.museum.exhibit.domain.ExternalIlluminanceReport;
import com.museum.exhibit.domain.LoanContract;
import com.museum.exhibit.domain.ReadingCheck;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * 借展照度核对：把外馆报送的逐条展柜照度读数与借展合同约定值（含容差）比对。
 * 纯领域逻辑，不做持久化。
 */
public final class LoanReconciler {

    /**
     * @param contract 借展合同（约定照度上限 + 容差）
     * @param report   外馆报送读数
     * @param checkedAt 核对日期
     */
    public ContractCheckResult reconcile(LoanContract contract, ExternalIlluminanceReport report,
                                        LocalDate checkedAt) {
        if (!contract.id().equals(report.contractId())) {
            throw new IllegalArgumentException(
                    "报告关联合同 " + report.contractId() + " 与传入合同 " + contract.id() + " 不一致");
        }
        BigDecimal allowedLimit = contract.allowedLimit();
        List<ReadingCheck> checks = new ArrayList<>();
        List<String> violations = new ArrayList<>();

        List<BigDecimal> readings = report.readingsLux();
        for (int i = 0; i < readings.size(); i++) {
            BigDecimal reported = readings.get(i);
            boolean within = reported.compareTo(allowedLimit) <= 0;
            checks.add(new ReadingCheck(i + 1, reported, allowedLimit, within));
            if (!within) {
                BigDecimal devPct = reported.subtract(contract.agreedLux())
                        .multiply(BigDecimal.valueOf(100))
                        .divide(contract.agreedLux(), 2, java.math.RoundingMode.HALF_UP);
                violations.add(String.format(
                        "第%d次读数 %.2f lx 超过合同约定 %.2f lx（容差 %s%%，允许上限 %.2f lx），偏差 %s%%",
                        i + 1, reported, contract.agreedLux(),
                        contract.tolerancePercent().stripTrailingZeros().toPlainString(),
                        allowedLimit, devPct.stripTrailingZeros().toPlainString()));
            }
        }

        return new ContractCheckResult(
                contract.id(), report.id(), violations.isEmpty(),
                contract.agreedLux(), contract.tolerancePercent(), allowedLimit,
                report.maxLux(), report.averageLux(), checks, violations, checkedAt);
    }
}
