package com.museum.exhibit.test;

import com.museum.exhibit.domain.PolicyConfig;
import com.museum.exhibit.service.MuseumExhibitService;
import com.museum.exhibit.time.MutableClock;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** 测试共用工厂与构造工具。 */
final class TestSupport {

    static final LocalDate TODAY = LocalDate.of(2026, 12, 3);

    private TestSupport() {
    }

    static MutableClock clock() {
        return MutableClock.of(2026, 12, 3);
    }

    static MuseumExhibitService service() {
        return new MuseumExhibitService(PolicyConfig.defaults(), clock());
    }

    static MuseumExhibitService service(PolicyConfig policy, MutableClock clock) {
        return new MuseumExhibitService(policy, clock);
    }

    static MuseumExhibitService serviceWithClock(MutableClock clock) {
        return new MuseumExhibitService(PolicyConfig.defaults(), clock);
    }

    static MuseumExhibitService serviceWithRestYears(int years, MutableClock clock) {
        PolicyConfig policy = new PolicyConfig(PolicyConfig.DEFAULT_WARNING_RATIO,
                PolicyConfig.DEFAULT_TOLERANCE_PERCENT, years, true);
        return new MuseumExhibitService(policy, clock);
    }

    static MuseumExhibitService.SegmentCommand seg(String subjectId, String date,
                                                   String lux, String hours) {
        return new MuseumExhibitService.SegmentCommand(
                subjectId, LocalDate.parse(date), new BigDecimal(lux), new BigDecimal(hours), null);
    }

    static MuseumExhibitService.SegmentCommand seg(String subjectId, String date,
                                                   String lux, String hours, String source) {
        return new MuseumExhibitService.SegmentCommand(
                subjectId, LocalDate.parse(date), new BigDecimal(lux), new BigDecimal(hours), source);
    }

    static MuseumExhibitService.ScheduleExhibitionCommand show(String id, String title,
                                                                String venue, String venueType,
                                                                List<MuseumExhibitService.SegmentCommand> segments) {
        return new MuseumExhibitService.ScheduleExhibitionCommand(
                id, title, venue, venueType,
                LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31), null, segments);
    }

    static List<MuseumExhibitService.SegmentCommand> segments(
            MuseumExhibitService.SegmentCommand... segs) {
        List<MuseumExhibitService.SegmentCommand> list = new ArrayList<>();
        for (MuseumExhibitService.SegmentCommand s : segs) {
            list.add(s);
        }
        return list;
    }
}
