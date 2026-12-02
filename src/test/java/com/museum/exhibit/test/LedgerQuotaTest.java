package com.museum.exhibit.test;

import com.museum.exhibit.domain.UsageStatus;
import com.museum.exhibit.domain.Warning;
import com.museum.exhibit.domain.WarningKind;
import com.museum.exhibit.service.MuseumExhibitService;

import java.util.List;

import static com.museum.exhibit.test.Assertions.assertBd;
import static com.museum.exhibit.test.Assertions.assertEquals;
import static com.museum.exhibit.test.Assertions.assertTrue;

/**
 * 年度台账累加：本馆展 + 借展都计入；跨年度按日期归年；对象间隔离；
 * 80% 预警边界、达限、超限触发休养。
 */
class LedgerQuotaTest {

    private MuseumExhibitService newService() {
        return TestSupport.service();
    }

    private void registerPaper(MuseumExhibitService svc, String id) {
        svc.registerArtifact(new MuseumExhibitService.RegisterArtifactCommand(
                id, "纸本设色书画" + id, "纸本书画", null));
    }

    @Test
    void accumulatesLocalShowsAndLoanIntoSameYearLedger() {
        MuseumExhibitService svc = newService();
        registerPaper(svc, "ART-1");

        svc.recordCompletedExhibition(TestSupport.show("EXH-1", "春展", "本馆", "LOCAL",
                TestSupport.segments(TestSupport.seg("ART-1", "2026-03-01", "45", "240"))));
        svc.recordCompletedExhibition(TestSupport.show("EXH-2", "夏展", "本馆", "LOCAL",
                TestSupport.segments(TestSupport.seg("ART-1", "2026-06-01", "50", "600"))));
        // 外馆借展：先按合同约定值排期（50×1500=75000，预测 115800 不超上限），
        // 结算时采用外馆实际报送照度与实际开放小时（51×1600=81600），实际累计超限。
        svc.registerContract(new MuseumExhibitService.ContractCommand(
                "C-1", "LOAN-1", "邻省博物馆", new java.math.BigDecimal("50"),
                java.math.BigDecimal.ZERO, java.time.LocalDate.of(2026, 9, 1),
                java.time.LocalDate.of(2026, 11, 30), List.of("ART-1")));
        var loanCmd = new MuseumExhibitService.ScheduleExhibitionCommand(
                "LOAN-1", "借展特展", "邻省博物馆", "LOAN_EXTERNAL",
                java.time.LocalDate.of(2026, 9, 1), java.time.LocalDate.of(2026, 11, 30), "C-1",
                TestSupport.segments(TestSupport.seg("ART-1", "2026-11-30", "50", "1500")));
        svc.scheduleExhibition(loanCmd);
        svc.startExhibition("LOAN-1");
        svc.completeExhibition("LOAN-1", TestSupport.segments(
                TestSupport.seg("ART-1", "2026-11-30", "51", "1600", "EXTERNAL_REPORT")));

        UsageStatus usage = svc.usage("ART-1", 2026);
        // 10800 + 30000 + 81600 = 122400
        assertBd("122400", usage.accumulatedLuxHours());
        assertBd("120000", usage.annualLimitLuxHours());
        assertTrue(usage.overLimit(), "122400 > 120000 应判超限");
        // 借展剂量确实来自外馆段；三笔明细（两本馆 + 一借展）
        assertEquals(3, svc.store().account("ART-1", 2026).postings().size());
        assertEquals(com.museum.exhibit.domain.ArtifactStatus.REST_REQUIRED,
                svc.subject("ART-1").status());
    }

    @Test
    void crossYearExhibitionSegmentsBucketBySegmentDate() {
        MuseumExhibitService svc = newService();
        registerPaper(svc, "ART-Y");
        svc.recordCompletedExhibition(TestSupport.show("EXH-Y", "跨年展", "本馆", "LOCAL",
                TestSupport.segments(
                        TestSupport.seg("ART-Y", "2026-12-31", "50", "100"),
                        TestSupport.seg("ART-Y", "2027-01-01", "50", "100"))));
        assertBd("5000", svc.accumulated("ART-Y", 2026));
        assertBd("5000", svc.accumulated("ART-Y", 2027));
        assertBd("0", svc.accumulated("ART-Y", 2025));
    }

    @Test
    void ledgersAreIsolatedBetweenSubjects() {
        MuseumExhibitService svc = newService();
        registerPaper(svc, "A");
        registerPaper(svc, "B");
        svc.recordCompletedExhibition(TestSupport.show("E1", "展A", "本馆", "LOCAL",
                TestSupport.segments(TestSupport.seg("A", "2026-05-01", "50", "100"))));
        assertBd("5000", svc.accumulated("A", 2026));
        assertBd("0", svc.accumulated("B", 2026));
    }

    @Test
    void warningFiresAt80PercentBoundary() {
        MuseumExhibitService svc = newService();
        registerPaper(svc, "W");
        // 恰好 96000 = 120000 × 0.8
        svc.recordHistoricalExposure("W", java.time.LocalDate.of(2026, 6, 1),
                new java.math.BigDecimal("50"), new java.math.BigDecimal("1920"), "SEED");
        UsageStatus usage = svc.usage("W", 2026);
        assertTrue(usage.nearLimit(), "96000 恰好达到 80% 预警线");
        assertTrue(svc.warnings(2026).stream()
                .anyMatch(w -> w.kind() == WarningKind.EXPOSURE_NEAR_LIMIT));
    }

    @Test
    void noWarningJustBelowThreshold() {
        MuseumExhibitService svc = newService();
        registerPaper(svc, "W2");
        // 95999 < 96000
        svc.recordHistoricalExposure("W2", java.time.LocalDate.of(2026, 6, 1),
                new java.math.BigDecimal("50"), new java.math.BigDecimal("1919.98"), "SEED");
        UsageStatus usage = svc.usage("W2", 2026);
        assertTrue(!usage.nearLimit(), "95999 低于 80% 线不应预警");
        assertTrue(svc.warnings(2026).stream()
                .noneMatch(w -> w.kind() == WarningKind.EXPOSURE_NEAR_LIMIT));
    }

    @Test
    void exactlyAtCapIsCriticalButNotOverLimitRest() {
        MuseumExhibitService svc = newService();
        registerPaper(svc, "CAP");
        svc.recordHistoricalExposure("CAP", java.time.LocalDate.of(2026, 6, 1),
                new java.math.BigDecimal("120000"), java.math.BigDecimal.ONE, "SEED");
        UsageStatus usage = svc.usage("CAP", 2026);
        assertTrue(usage.atOrOverLimit());
        assertTrue(!usage.overLimit(), "恰好等于上限不算超限");
        com.museum.exhibit.test.Assertions.assertNull(svc.restRecord("CAP"));
        assertTrue(svc.warnings(2026).stream()
                .anyMatch(w -> w.level() == com.museum.exhibit.domain.WarningLevel.CRITICAL
                        && w.kind() == WarningKind.EXPOSURE_OVER_LIMIT));
    }

    @Test
    void overCapCreatesRestRecordAndCriticalWarnings() {
        MuseumExhibitService svc = newService();
        registerPaper(svc, "OVER");
        svc.recordHistoricalExposure("OVER", java.time.LocalDate.of(2026, 12, 3),
                new java.math.BigDecimal("122400"), java.math.BigDecimal.ONE, "SEED");
        var rest = svc.restRecord("OVER");
        com.museum.exhibit.test.Assertions.assertNotNull(rest);
        assertEquals(java.time.LocalDate.of(2026, 12, 3), rest.triggeredDate());
        assertEquals(3, rest.requiredYears());
        assertEquals(java.time.LocalDate.of(2029, 12, 3), rest.eligibleDate());
        assertTrue(svc.isInRest("OVER"));
        List<Warning> ws = svc.warnings(2026);
        assertTrue(ws.stream().anyMatch(w -> w.kind() == WarningKind.REST_REQUIRED));
        assertTrue(ws.stream().anyMatch(w -> w.kind() == WarningKind.EXPOSURE_OVER_LIMIT));
        assertEquals(com.museum.exhibit.domain.ArtifactStatus.REST_REQUIRED,
                svc.subject("OVER").status());
    }
}
