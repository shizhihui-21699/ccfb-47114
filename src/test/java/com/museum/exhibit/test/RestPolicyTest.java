package com.museum.exhibit.test;

import com.museum.exhibit.domain.PlanningRejectedException;
import com.museum.exhibit.domain.PolicyConfig;
import com.museum.exhibit.service.MuseumExhibitService;
import com.museum.exhibit.time.MutableClock;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static com.museum.exhibit.test.Assertions.assertFalse;
import static com.museum.exhibit.test.Assertions.assertThrows;
import static com.museum.exhibit.test.Assertions.assertTrue;

/**
 * 超限→入库休息规定年限→届满才可再展；含满期当日边界、可配置年限、
 * 排期预测超上限阻断、已排期承诺合并计算。
 */
class RestPolicyTest {

    private MuseumExhibitService overloadedService(MutableClock clock) {
        MuseumExhibitService svc = TestSupport.serviceWithClock(clock);
        svc.registerArtifact(new MuseumExhibitService.RegisterArtifactCommand(
                "ART-R", "纸本画卷", "纸本书画", null));
        // 2026-12-03 结算一笔 122400，超过 120000 上限 → 触发 3 年休养
        svc.recordHistoricalExposure("ART-R", LocalDate.of(2026, 12, 3),
                new BigDecimal("122400"), BigDecimal.ONE, "SEED");
        return svc;
    }

    private MuseumExhibitService.ScheduleExhibitionCommand futureShow(String id, LocalDate segmentDate) {
        return new MuseumExhibitService.ScheduleExhibitionCommand(
                id, "未来展", "本馆", "LOCAL",
                segmentDate, segmentDate.plusDays(30), null,
                List.of(TestSupport.seg("ART-R", segmentDate.toString(), "50", "100")));
    }

    @Test
    void blockedDuringRestPeriod() {
        MutableClock clock = TestSupport.clock(); // 2026-12-03
        MuseumExhibitService svc = overloadedService(clock);
        assertTrue(svc.isInRest("ART-R"));

        PlanningRejectedException ex = assertThrows(PlanningRejectedException.class,
                () -> svc.scheduleExhibition(futureShow("EXH-2027", LocalDate.of(2027, 3, 1))));
        assertTrue(ex.getMessage().contains("休养"), "阻断原因应说明休养: " + ex.getMessage());
        assertTrue(ex.blockers().stream().anyMatch(b -> b.contains("2029-12-03")));
    }

    @Test
    void stillBlockedOneDayBeforeEligibleDate() {
        MutableClock clock = TestSupport.clock();
        MuseumExhibitService svc = overloadedService(clock);
        clock.set(LocalDate.of(2029, 12, 2));
        assertTrue(svc.isInRest("ART-R"), "到期前一天仍在休养期");
        assertThrows(PlanningRejectedException.class,
                () -> svc.scheduleExhibition(futureShow("EXH-X", LocalDate.of(2030, 1, 1))));
    }

    @Test
    void allowedExactlyOnEligibleDateBoundary() {
        MutableClock clock = TestSupport.clock();
        MuseumExhibitService svc = overloadedService(clock);
        clock.set(LocalDate.of(2029, 12, 3)); // 满 3 年当日
        assertFalse(svc.isInRest("ART-R"), "满期当日应解除休养");

        var exhibition = svc.scheduleExhibition(futureShow("EXH-2030", LocalDate.of(2030, 3, 1)));
        com.museum.exhibit.test.Assertions.assertNotNull(exhibition);
        assertEqualsStatus(exhibition);
    }

    private static void assertEqualsStatus(com.museum.exhibit.domain.Exhibition ex) {
        com.museum.exhibit.test.Assertions.assertEquals(
                com.museum.exhibit.domain.ExhibitionStatus.PLANNED, ex.status());
    }

    @Test
    void restYearsAreConfigurable() {
        MutableClock clock = TestSupport.clock();
        PolicyConfig policy = new PolicyConfig(PolicyConfig.DEFAULT_WARNING_RATIO,
                PolicyConfig.DEFAULT_TOLERANCE_PERCENT, 2, true);
        MuseumExhibitService svc = TestSupport.service(policy, clock);
        svc.registerArtifact(new MuseumExhibitService.RegisterArtifactCommand(
                "ART-R2", "织绣袍", "织绣", null));
        svc.recordHistoricalExposure("ART-R2", LocalDate.of(2026, 12, 3),
                new BigDecimal("120001"), BigDecimal.ONE, "SEED");
        var rest = svc.restRecord("ART-R2");
        com.museum.exhibit.test.Assertions.assertEquals(2, rest.requiredYears());
        com.museum.exhibit.test.Assertions.assertEquals(LocalDate.of(2028, 12, 3), rest.eligibleDate());

        clock.set(LocalDate.of(2028, 12, 2));
        assertThrows(PlanningRejectedException.class,
                () -> svc.scheduleExhibition(
                        new MuseumExhibitService.ScheduleExhibitionCommand("E", "展", "本馆", "LOCAL",
                                LocalDate.of(2029, 1, 1), LocalDate.of(2029, 2, 1), null,
                                List.of(TestSupport.seg("ART-R2", "2029-01-10", "50", "10")))));
        clock.set(LocalDate.of(2028, 12, 3));
        svc.scheduleExhibition(
                new MuseumExhibitService.ScheduleExhibitionCommand("E2", "展", "本馆", "LOCAL",
                        LocalDate.of(2029, 1, 1), LocalDate.of(2029, 2, 1), null,
                        List.of(TestSupport.seg("ART-R2", "2029-01-10", "50", "10"))));
    }

    @Test
    void normalItemNeverEntersRest() {
        MuseumExhibitService svc = TestSupport.service();
        svc.registerArtifact("ART-N", "普通书画", "纸本书画");
        svc.recordCompletedExhibition(TestSupport.show("E1", "展", "本馆", "LOCAL",
                TestSupport.segments(TestSupport.seg("ART-N", "2026-05-01", "50", "1000"))));
        com.museum.exhibit.test.Assertions.assertNull(svc.restRecord("ART-N"));
        svc.scheduleExhibition(new MuseumExhibitService.ScheduleExhibitionCommand(
                "E2", "再展", "本馆", "LOCAL", LocalDate.of(2026, 8, 1), LocalDate.of(2026, 9, 1), null,
                List.of(TestSupport.seg("ART-N", "2026-08-01", "50", "100"))));
    }

    @Test
    void planBlocksWhenProjectedAnnualTotalExceedsCap() {
        MuseumExhibitService svc = TestSupport.service();
        svc.registerArtifact("ART-P", "纸本", "纸本书画");
        // 已入账 110000
        svc.recordHistoricalExposure("ART-P", LocalDate.of(2026, 1, 1),
                new BigDecimal("110000"), BigDecimal.ONE, "SEED");
        // 本次计划 50×300 = 15000 → 预测 125000 > 120000
        var plan = svc.planExhibition(new MuseumExhibitService.ScheduleExhibitionCommand(
                "PLAN-1", "超量展", "本馆", "LOCAL", LocalDate.of(2026, 6, 1), LocalDate.of(2026, 7, 1), null,
                List.of(TestSupport.seg("ART-P", "2026-06-01", "50", "300"))));
        assertFalse(plan.feasible());
        assertTrue(plan.blockers().stream().anyMatch(b -> b.contains("超过年度上限")));
        assertThrows(PlanningRejectedException.class,
                () -> svc.scheduleExhibition(new MuseumExhibitService.ScheduleExhibitionCommand(
                        "SCH-1", "超量展", "本馆", "LOCAL", LocalDate.of(2026, 6, 1), LocalDate.of(2026, 7, 1), null,
                        List.of(TestSupport.seg("ART-P", "2026-06-01", "50", "300")))));
    }

    @Test
    void planNearCapWarnsButStillSchedules() {
        MuseumExhibitService svc = TestSupport.service();
        svc.registerArtifact("ART-NEAR", "纸本", "纸本书画");
        svc.recordHistoricalExposure("ART-NEAR", LocalDate.of(2026, 1, 1),
                new BigDecimal("40800"), BigDecimal.ONE, "SEED");
        // 计划 50×1500 = 75000 → 预测 115800（96.5%），在 80%~100% 之间
        var cmd = new MuseumExhibitService.ScheduleExhibitionCommand(
                "SCH-NEAR", "临近上限展", "本馆", "LOCAL",
                LocalDate.of(2026, 9, 1), LocalDate.of(2026, 11, 30), null,
                List.of(TestSupport.seg("ART-NEAR", "2026-11-30", "50", "1500")));
        var plan = svc.planExhibition(cmd);
        assertTrue(plan.feasible());
        assertTrue(plan.warnings().size() >= 1);
        svc.scheduleExhibition(cmd);
        assertTrue(svc.warnings(2026).stream()
                .anyMatch(w -> w.kind() == com.museum.exhibit.domain.WarningKind.PLAN_PROJECTED_NEAR_LIMIT));
    }

    @Test
    void committedPlannedShowsCountTowardProjection() {
        MuseumExhibitService svc = TestSupport.service();
        svc.registerArtifact("ART-C", "纸本", "纸本书画");
        // 已排期一场 60000（未结算）
        svc.scheduleExhibition(new MuseumExhibitService.ScheduleExhibitionCommand(
                "EXH-A", "已排期", "本馆", "LOCAL", LocalDate.of(2026, 3, 1), LocalDate.of(2026, 4, 1), null,
                List.of(TestSupport.seg("ART-C", "2026-03-15", "50", "1200"))));
        // 再排 60000 → 合计恰好 120000，不超（先预演，再正式排期落库）
        var cmdB = new MuseumExhibitService.ScheduleExhibitionCommand(
                "EXH-B", "第二场", "本馆", "LOCAL", LocalDate.of(2026, 5, 1), LocalDate.of(2026, 6, 1), null,
                List.of(TestSupport.seg("ART-C", "2026-05-15", "50", "1200")));
        var atCap = svc.planExhibition(cmdB);
        assertTrue(atCap.feasible(), "两场合计恰好等于上限应允许");
        svc.scheduleExhibition(cmdB);
        // 再加 50 lx·h → 已承诺 120000 + 本次 50 = 120050 超限阻断
        var over = svc.planExhibition(new MuseumExhibitService.ScheduleExhibitionCommand(
                "PLAN-C", "第三场", "本馆", "LOCAL", LocalDate.of(2026, 7, 1), LocalDate.of(2026, 8, 1), null,
                List.of(TestSupport.seg("ART-C", "2026-07-15", "50", "1"))));
        assertFalse(over.feasible());
    }
}
