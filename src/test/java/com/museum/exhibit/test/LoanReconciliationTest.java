package com.museum.exhibit.test;

import com.museum.exhibit.domain.ContractCheckResult;
import com.museum.exhibit.domain.ExternalIlluminanceReport;
import com.museum.exhibit.domain.LoanContract;
import com.museum.exhibit.domain.WarningKind;
import com.museum.exhibit.service.LoanReconciler;
import com.museum.exhibit.service.MuseumExhibitService;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static com.museum.exhibit.test.Assertions.assertBd;
import static com.museum.exhibit.test.Assertions.assertEquals;
import static com.museum.exhibit.test.Assertions.assertThrows;
import static com.museum.exhibit.test.Assertions.assertTrue;

class LoanReconciliationTest {

    private final LoanReconciler reconciler = new LoanReconciler();
    private final LocalDate now = LocalDate.of(2026, 12, 3);

    private LoanContract contract(String id, String agreed, String tolerancePct) {
        return new LoanContract(id, "EXH-L", "邻省博物馆", new BigDecimal(agreed),
                new BigDecimal(tolerancePct), LocalDate.of(2026, 9, 1), LocalDate.of(2026, 11, 30),
                List.of("ART-1"));
    }

    private ExternalIlluminanceReport report(String contractId, String... readings) {
        List<BigDecimal> list = java.util.Arrays.stream(readings).map(BigDecimal::new).toList();
        return new ExternalIlluminanceReport("RPT-1", contractId, now, list);
    }

    @Test
    void allReadingsWithinContractPasses() {
        ContractCheckResult result = reconciler.reconcile(
                contract("C-1", "50", "0"), report("C-1", "44", "47", "49", "50"), now);
        assertTrue(result.withinContract());
        assertEquals(4, result.readings().size());
        assertBd("50", result.allowedLimit());
        assertBd("50", result.maxReportedLux());
        assertBd("47.5000", result.averageReportedLux());
        assertTrue(result.violations().isEmpty());
        // 恰好等于上限不算超限
        assertTrue(result.readings().get(3).within());
    }

    @Test
    void readingsAboveAgreedAreViolationsWithDetails() {
        ContractCheckResult result = reconciler.reconcile(
                contract("C-2", "50", "0"), report("C-2", "46", "49", "52", "57"), now);
        assertTrue(!result.withinContract());
        assertEquals(2, result.violations().size());
        assertTrue(!result.readings().get(2).within(), "52 > 50 越限");
        assertTrue(!result.readings().get(3).within(), "57 > 50 越限");
        assertBd("57", result.maxReportedLux());
        assertBd("51.0000", result.averageReportedLux());
        assertBd("14", result.maxDeviationPercent());
        assertTrue(result.violations().get(1).contains("57"));
    }

    @Test
    void toleranceShiftsAllowedLimitAtBoundary() {
        LoanContract tolerant = contract("C-3", "50", "10"); // 允许 55
        ContractCheckResult atBoundary = reconciler.reconcile(
                tolerant, report("C-3", "54", "55"), now);
        assertTrue(atBoundary.withinContract(), "容差 10% 时 55 恰好允许");

        ContractCheckResult over = reconciler.reconcile(
                tolerant, report("C-3", "55.01"), now);
        assertTrue(!over.withinContract());
    }

    @Test
    void reportForDifferentContractIsRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> reconciler.reconcile(contract("C-A", "50", "0"), report("C-B", "50"), now));
    }

    @Test
    void servicePersistsCheckAndRaisesMismatchWarning() {
        MuseumExhibitService svc = TestSupport.service();
        svc.registerArtifact("ART-1", "纸本画卷", "纸本书画");
        svc.registerContract(new MuseumExhibitService.ContractCommand(
                "C-9", "EXH-L", "外馆甲", new BigDecimal("50"), BigDecimal.ZERO,
                LocalDate.of(2026, 9, 1), LocalDate.of(2026, 11, 30), List.of("ART-1")));

        ContractCheckResult bad = svc.submitIlluminanceReport(
                new MuseumExhibitService.ReportCommand("RPT-9", "C-9", now,
                        List.of(new BigDecimal("48"), new BigDecimal("58"))));
        assertTrue(!bad.withinContract());
        assertTrue(svc.warnings().stream()
                .anyMatch(w -> w.kind() == WarningKind.CONTRACT_ILLUMINANCE_MISMATCH
                        && w.message().contains("C-9") && w.message().contains("58")));
        // 最新核对结果可查
        assertEquals(false, svc.latestCheck("C-9").withinContract());

        // 合格报告不产生合同不符告警
        MuseumExhibitService svc2 = TestSupport.service();
        svc2.registerArtifact("ART-1", "纸本画卷", "纸本书画");
        svc2.registerContract(new MuseumExhibitService.ContractCommand(
                "C-10", "EXH-L2", "外馆乙", new BigDecimal("50"), BigDecimal.ZERO,
                LocalDate.of(2026, 9, 1), LocalDate.of(2026, 11, 30), List.of("ART-1")));
        ContractCheckResult ok = svc2.submitIlluminanceReport(
                new MuseumExhibitService.ReportCommand("RPT-10", "C-10", now,
                        List.of(new BigDecimal("45"), new BigDecimal("49"))));
        assertTrue(ok.withinContract());
        assertTrue(svc2.warnings().stream()
                .noneMatch(w -> w.kind() == WarningKind.CONTRACT_ILLUMINANCE_MISMATCH));
    }

    @Test
    void loanDoseUsesReportedActualsAndOverLimitTriggersRest() {
        MuseumExhibitService svc = TestSupport.service(); // 时钟固定 2026-12-03
        svc.registerArtifact("ART-LOAN", "纸本立轴", "纸本书画");
        // 本馆两次展出累计 40800
        svc.recordCompletedExhibition(TestSupport.show("EXH-A", "春展", "本馆", "LOCAL",
                TestSupport.segments(TestSupport.seg("ART-LOAN", "2026-03-01", "45", "240"))));
        svc.recordCompletedExhibition(TestSupport.show("EXH-B", "夏展", "本馆", "LOCAL",
                TestSupport.segments(TestSupport.seg("ART-LOAN", "2026-06-01", "50", "600"))));
        // 借展合同约定 50 lx
        svc.registerContract(new MuseumExhibitService.ContractCommand(
                "C-L", "EXH-LOAN", "外馆丙", new BigDecimal("50"), BigDecimal.ZERO,
                LocalDate.of(2026, 9, 1), LocalDate.of(2026, 11, 30), List.of("ART-LOAN")));
        // 按合同值排期（50×1500=75000，预测 115800，预警但可行）
        var loanCmd = new MuseumExhibitService.ScheduleExhibitionCommand(
                "EXH-LOAN", "外馆借展", "外馆丙", "LOAN_EXTERNAL",
                LocalDate.of(2026, 9, 1), LocalDate.of(2026, 11, 30), "C-L",
                List.of(TestSupport.seg("ART-LOAN", "2026-11-30", "50", "1500")));
        var plan = svc.planExhibition(loanCmd);
        assertTrue(plan.feasible());
        assertTrue(plan.warnings().size() >= 1);
        svc.scheduleExhibition(loanCmd);
        svc.startExhibition("EXH-LOAN");

        // 外馆报送：均值 51，实际开放 1600h → 81600
        ContractCheckResult check = svc.submitIlluminanceReport(
                new MuseumExhibitService.ReportCommand("RPT-L", "C-L", LocalDate.of(2026, 12, 1),
                        List.of(new BigDecimal("46"), new BigDecimal("49"),
                                new BigDecimal("52"), new BigDecimal("57"))));
        assertTrue(!check.withinContract());
        svc.completeExhibition("EXH-LOAN", List.of(
                TestSupport.seg("ART-LOAN", "2026-11-30",
                        check.averageReportedLux().toPlainString(), "1600", "EXTERNAL_REPORT")));

        assertBd("122400", svc.accumulated("ART-LOAN", 2026));
        var rest = svc.restRecord("ART-LOAN");
        com.museum.exhibit.test.Assertions.assertNotNull(rest);
        assertEquals(LocalDate.of(2029, 12, 3), rest.eligibleDate());
        // 借展结束后展览状态为已结束
        assertEquals(com.museum.exhibit.domain.ExhibitionStatus.COMPLETED,
                svc.exhibition("EXH-LOAN").status());
    }

    @Test
    void settleLoanWithReportAppliesAverageLuxToPlannedHours() {
        MuseumExhibitService svc = TestSupport.service();
        svc.registerArtifact("ART-L2", "织绣", "织绣");
        svc.registerContract(new MuseumExhibitService.ContractCommand(
                "C-L2", "EXH-L2", "外馆丁", new BigDecimal("50"), BigDecimal.ZERO,
                LocalDate.of(2026, 5, 1), LocalDate.of(2026, 6, 1), List.of("ART-L2")));
        svc.scheduleExhibition(new MuseumExhibitService.ScheduleExhibitionCommand(
                "EXH-L2", "借展", "外馆丁", "LOAN_EXTERNAL",
                LocalDate.of(2026, 5, 1), LocalDate.of(2026, 6, 1), "C-L2",
                List.of(TestSupport.seg("ART-L2", "2026-06-01", "50", "1000"))));
        svc.startExhibition("EXH-L2");
        svc.submitIlluminanceReport(new MuseumExhibitService.ReportCommand(
                "RPT-L2", "C-L2", LocalDate.of(2026, 6, 2),
                List.of(new BigDecimal("44"), new BigDecimal("47"), new BigDecimal("49"), new BigDecimal("50"))));
        svc.settleLoanWithReport("EXH-L2", "RPT-L2");
        // 平均 47.5 × 计划小时 1000 = 47500
        assertBd("47500", svc.accumulated("ART-L2", 2026));
    }
}
