package com.museum.exhibit.test;

import com.museum.exhibit.calc.RotationPlanner;
import com.museum.exhibit.domain.PlanningRejectedException;
import com.museum.exhibit.service.MuseumExhibitService;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static com.museum.exhibit.test.Assertions.assertBd;
import static com.museum.exhibit.test.Assertions.assertEquals;
import static com.museum.exhibit.test.Assertions.assertFalse;
import static com.museum.exhibit.test.Assertions.assertNotNull;
import static com.museum.exhibit.test.Assertions.assertThrows;
import static com.museum.exhibit.test.Assertions.assertTrue;

/**
 * 同一套册页轮流翻页：各开页独立计量、独立预警/休养；
 * 整套册页排展时逐页校验，任一页在休养期则整展被阻断。
 */
class AlbumTest {

    private static final List<String> LEAF_IDS =
            List.of("PAGE-1", "PAGE-2", "PAGE-3", "PAGE-4", "PAGE-5", "PAGE-6");

    private MuseumExhibitService serviceWithAlbum() {
        MuseumExhibitService svc = TestSupport.service();
        List<MuseumExhibitService.LeafCommand> leaves = new ArrayList<>();
        for (int i = 0; i < LEAF_IDS.size(); i++) {
            leaves.add(new MuseumExhibitService.LeafCommand(LEAF_IDS.get(i), "花卉册第" + (i + 1) + "开"));
        }
        svc.registerAlbum(new MuseumExhibitService.RegisterAlbumCommand(
                "ALBUM-1", "《花卉册》", "纸本设色册页", leaves));
        return svc;
    }

    @Test
    void albumLeavesAreIndependentLightSubjects() {
        MuseumExhibitService svc = serviceWithAlbum();
        assertEquals(6, svc.album("ALBUM-1").leafCount());
        for (String id : LEAF_IDS) {
            assertEquals(com.museum.exhibit.domain.LightSensitivityGrade.PAPER_TEXTILE,
                    svc.subject(id).grade());
        }
        // 册页 id 本身不是计量对象
        assertThrows(com.museum.exhibit.domain.NotFoundException.class, () -> svc.subject("ALBUM-1"));
    }

    @Test
    void equalRotationPostsSeparateDoseToEachLeaf() {
        MuseumExhibitService svc = serviceWithAlbum();
        RotationPlanner planner = new RotationPlanner();
        Map<String, BigDecimal> hours = planner.equalAllocation(new BigDecimal("300"), LEAF_IDS);

        List<MuseumExhibitService.SegmentCommand> segments = new ArrayList<>();
        for (String leafId : LEAF_IDS) {
            segments.add(new MuseumExhibitService.SegmentCommand(
                    leafId, LocalDate.of(2026, 5, 10), new BigDecimal("50"), hours.get(leafId), null));
        }
        svc.recordCompletedExhibition(TestSupport.show(
                "EXH-ROT-1", "册页轮流翻页展", "本馆", "LOCAL", segments));

        for (String leafId : LEAF_IDS) {
            assertBd("2500", svc.accumulated(leafId, 2026)); // 50 lx × 50h
        }
    }

    @Test
    void differentRotationHoursGiveDifferentLeafTotals() {
        MuseumExhibitService svc = serviceWithAlbum();
        // 第一场：均分 300h → 每页 50h → 每页 2500
        Map<String, BigDecimal> equal = new RotationPlanner()
                .equalAllocation(new BigDecimal("300"), LEAF_IDS);
        List<MuseumExhibitService.SegmentCommand> first = new ArrayList<>();
        for (String id : LEAF_IDS) {
            first.add(TestSupport.seg(id, "2026-05-10", "50", equal.get(id).toPlainString()));
        }
        svc.recordCompletedExhibition(TestSupport.show("E1", "轮转一", "本馆", "LOCAL", first));

        // 第二场：各页实际翻页时长不同
        String[] hours = {"200", "180", "160", "140", "120", "100"};
        List<MuseumExhibitService.SegmentCommand> second = new ArrayList<>();
        for (int i = 0; i < LEAF_IDS.size(); i++) {
            second.add(TestSupport.seg(LEAF_IDS.get(i), "2026-09-10", "50", hours[i]));
        }
        svc.recordCompletedExhibition(TestSupport.show("E2", "轮转二", "本馆", "LOCAL", second));

        // PAGE-1: 2500 + 50×200=10000 → 12500；PAGE-6: 2500 + 50×100=5000 → 7500
        assertBd("12500", svc.accumulated("PAGE-1", 2026));
        assertBd("11500", svc.accumulated("PAGE-2", 2026));
        assertBd("7500", svc.accumulated("PAGE-6", 2026));
        // 台账明细按页分别保留
        assertEquals(2, svc.store().account("PAGE-1", 2026).postings().size());
        assertEquals(2, svc.store().account("PAGE-6", 2026).postings().size());
    }

    @Test
    void oneLeafOverLimitEntersRestIndependentlyAndBlocksAlbumShow() {
        MuseumExhibitService svc = serviceWithAlbum();
        // PAGE-1 先累计 102500（85.4%，预警）
        svc.recordHistoricalExposure("PAGE-1", LocalDate.of(2026, 11, 30),
                new BigDecimal("102500"), BigDecimal.ONE, "SEED");
        var usage = svc.usage("PAGE-1", 2026);
        assertTrue(usage.nearLimit());

        // 再给 PAGE-1 办一场重点页展：计划 300h（计划剂量 15000，预测 117500 可行），
        // 展后实际翻页 400h（实际剂量 20000）→ 122500 超限，触发该开独立休养。
        var badCmd = TestSupport.show("E-BAD", "重点页特展", "本馆", "LOCAL",
                TestSupport.segments(TestSupport.seg("PAGE-1", "2026-12-01", "50", "300")));
        assertTrue(svc.planExhibition(badCmd).feasible());
        svc.scheduleExhibition(badCmd);
        svc.startExhibition("E-BAD");
        svc.completeExhibition("E-BAD",
                TestSupport.segments(TestSupport.seg("PAGE-1", "2026-12-01", "50", "400")));
        assertBd("122500", svc.accumulated("PAGE-1", 2026));
        assertNotNull(svc.restRecord("PAGE-1"));
        assertEquals(LocalDate.of(2029, 12, 3), svc.restRecord("PAGE-1").eligibleDate());

        // 其他页不受影响、无休养记录
        com.museum.exhibit.test.Assertions.assertNull(svc.restRecord("PAGE-2"));
        assertFalse(svc.isInRest("PAGE-2"));

        // 整套册页再展（含 PAGE-1）被阻断
        List<MuseumExhibitService.SegmentCommand> albumShow = new ArrayList<>();
        for (String id : LEAF_IDS) {
            albumShow.add(TestSupport.seg(id, "2027-03-01", "50", "20"));
        }
        PlanningRejectedException ex = assertThrows(PlanningRejectedException.class,
                () -> svc.scheduleExhibition(TestSupport.show("E-2027", "册页再展", "本馆", "LOCAL", albumShow)));
        assertTrue(ex.blockers().stream()
                .anyMatch(b -> b.contains("PAGE-1") || b.contains("第1开") || b.contains("休养")),
                "应指出第一开处于休养: " + ex.getMessage());

        // 只展未超限的 PAGE-2 仍然可以排期
        svc.scheduleExhibition(TestSupport.show("E-P2", "第二开单独展", "本馆", "LOCAL",
                TestSupport.segments(TestSupport.seg("PAGE-2", "2027-03-01", "50", "20"))));
    }

    @Test
    void albumLoanRotationCountsEachLeafWithReportedLux() {
        MuseumExhibitService svc = serviceWithAlbum();
        // 整套册页借展：外馆报送均值 48 lx，六页轮流各 100h
        List<MuseumExhibitService.SegmentCommand> segments = new ArrayList<>();
        for (String id : LEAF_IDS) {
            segments.add(TestSupport.seg(id, "2026-10-15", "48", "100", "EXTERNAL_REPORT"));
        }
        svc.recordCompletedExhibition(TestSupport.show(
                "LOAN-ALBUM", "册页外馆轮展", "外馆美术馆", "LOAN_EXTERNAL", segments));
        for (String id : LEAF_IDS) {
            assertBd("4800", svc.accumulated(id, 2026)); // 48 × 100
        }
    }
}
