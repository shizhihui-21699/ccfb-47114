package com.museum.exhibit.test;

import com.museum.exhibit.domain.ExhibitionStatus;
import com.museum.exhibit.domain.NotFoundException;
import com.museum.exhibit.domain.ValidationException;
import com.museum.exhibit.service.MuseumExhibitService;

import java.util.List;

import static com.museum.exhibit.test.Assertions.assertEquals;
import static com.museum.exhibit.test.Assertions.assertThrows;
import static com.museum.exhibit.test.Assertions.assertTrue;

/** 展览状态机、命令校验与服务装配层面的测试。 */
class LifecycleServiceTest {

    @Test
    void exhibitionLifecycleTransitionsAndPostsLedger() {
        MuseumExhibitService svc = TestSupport.service();
        svc.registerArtifact("ART-1", "书画", "纸本书画");

        var cmd = TestSupport.show("EXH-1", "特展", "本馆", "LOCAL",
                TestSupport.segments(TestSupport.seg("ART-1", "2026-04-01", "50", "200")));
        var ex = svc.scheduleExhibition(cmd);
        assertEquals(ExhibitionStatus.PLANNED, ex.status());
        assertEquals(com.museum.exhibit.domain.ArtifactStatus.IN_STORAGE, svc.subject("ART-1").status());

        svc.startExhibition("EXH-1");
        assertEquals(ExhibitionStatus.ONGOING, svc.exhibition("EXH-1").status());
        assertEquals(com.museum.exhibit.domain.ArtifactStatus.ON_EXHIBITION, svc.subject("ART-1").status());

        svc.completeExhibition("EXH-1");
        assertEquals(ExhibitionStatus.COMPLETED, svc.exhibition("EXH-1").status());
        assertEquals(com.museum.exhibit.domain.ArtifactStatus.IN_STORAGE, svc.subject("ART-1").status());
        // 50 lx × 200h = 10000 lx·h
        assertEquals("10000", svc.accumulated("ART-1", 2026).stripTrailingZeros().toPlainString());
    }

    @Test
    void cannotCompleteTwice() {
        MuseumExhibitService svc = TestSupport.service();
        svc.registerArtifact("ART-1", "书画", "纸本书画");
        svc.recordCompletedExhibition(TestSupport.show("EXH-1", "展", "本馆", "LOCAL",
                TestSupport.segments(TestSupport.seg("ART-1", "2026-04-01", "50", "10"))));
        assertThrows(IllegalStateException.class, () -> svc.completeExhibition("EXH-1"));
    }

    @Test
    void cancelMovesBackToStorage() {
        MuseumExhibitService svc = TestSupport.service();
        svc.registerArtifact("ART-1", "书画", "纸本书画");
        svc.scheduleExhibition(TestSupport.show("EXH-C", "将取消", "本馆", "LOCAL",
                TestSupport.segments(TestSupport.seg("ART-1", "2026-04-01", "50", "10"))));
        svc.startExhibition("EXH-C");
        svc.cancelExhibition("EXH-C");
        assertEquals(ExhibitionStatus.CANCELLED, svc.exhibition("EXH-C").status());
        assertEquals(com.museum.exhibit.domain.ArtifactStatus.IN_STORAGE, svc.subject("ART-1").status());
        // 取消的展览不进台账
        assertEquals("0", svc.accumulated("ART-1", 2026).toPlainString());
    }

    @Test
    void unknownSubjectAndDuplicateIdsAreRejected() {
        MuseumExhibitService svc = TestSupport.service();
        assertThrows(NotFoundException.class, () -> svc.scheduleExhibition(
                TestSupport.show("EXH-X", "展", "本馆", "LOCAL",
                        TestSupport.segments(TestSupport.seg("GHOST", "2026-04-01", "50", "10")))));

        svc.registerArtifact("ART-1", "书画", "纸本书画");
        var cmd = TestSupport.show("EXH-DUP", "展", "本馆", "LOCAL",
                TestSupport.segments(TestSupport.seg("ART-1", "2026-04-01", "50", "10")));
        svc.scheduleExhibition(cmd);
        assertThrows(ValidationException.class, () -> svc.scheduleExhibition(cmd));
        assertThrows(ValidationException.class, () -> svc.registerArtifact(
                new MuseumExhibitService.RegisterArtifactCommand("ART-1", "重复", "纸本书画", null)));
    }

    @Test
    void insonsensitiveGradeHasNoAnnualCap() {
        MuseumExhibitService svc = TestSupport.service();
        svc.registerArtifact("BRONZE-1", "青铜鼎", "青铜器");
        // 300 lx × 2000h = 600000，对不敏感类不设年度硬上限，不产生超限休养
        svc.recordCompletedExhibition(TestSupport.show("EXH-B", "青铜展", "本馆", "LOCAL",
                TestSupport.segments(TestSupport.seg("BRONZE-1", "2026-06-01", "300", "2000"))));
        var usage = svc.usage("BRONZE-1", 2026);
        assertTrue(!usage.capEnforced());
        com.museum.exhibit.test.Assertions.assertNull(svc.restRecord("BRONZE-1"));
        assertEquals("600000", svc.accumulated("BRONZE-1", 2026).stripTrailingZeros().toPlainString());
    }

    @Test
    void allUsageCoversArtifactsAndLeaves() {
        MuseumExhibitService svc = TestSupport.service();
        svc.registerArtifact("A1", "书画", "纸本书画");
        svc.registerAlbum(new MuseumExhibitService.RegisterAlbumCommand(
                "ALB-1", "册页", "册页",
                List.of(new MuseumExhibitService.LeafCommand("L1", "第一开"))));
        List<?> usage = svc.allUsage(2026);
        assertEquals(2, usage.size());
    }
}
