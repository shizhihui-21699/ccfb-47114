package com.museum.exhibit.test;

import com.museum.exhibit.calc.ExposureCalculator;
import com.museum.exhibit.calc.RotationPlanner;
import com.museum.exhibit.domain.ExposureSegment;
import com.museum.exhibit.domain.ExposureSource;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static com.museum.exhibit.test.Assertions.assertBd;
import static com.museum.exhibit.test.Assertions.assertEquals;
import static com.museum.exhibit.test.Assertions.assertThrows;
import static com.museum.exhibit.test.Assertions.assertTrue;

class CalculatorTest {

    private final ExposureCalculator calculator = new ExposureCalculator();
    private final RotationPlanner rotation = new RotationPlanner();

    @Test
    void doseIsLuxTimesOpenHours() {
        ExposureSegment s = new ExposureSegment("A1", LocalDate.of(2026, 3, 1),
                new BigDecimal("45"), new BigDecimal("240"), ExposureSource.RECORDED);
        assertBd("10800", calculator.dose(s));
        assertBd("10800", s.doseLuxHours());
    }

    @Test
    void doseSupportsFractionalMeasurements() {
        ExposureSegment s = new ExposureSegment("A1", LocalDate.of(2026, 9, 1),
                new BigDecimal("47.5"), new BigDecimal("1000"), ExposureSource.EXTERNAL_REPORT);
        assertBd("47500.0", calculator.dose(s));
    }

    @Test
    void totalDoseSumsSegments() {
        List<ExposureSegment> segs = List.of(
                ExposureSegment.of("A1", LocalDate.of(2026, 1, 1), "50", "100", ExposureSource.RECORDED),
                ExposureSegment.of("A1", LocalDate.of(2026, 2, 1), "50", "200", ExposureSource.RECORDED),
                ExposureSegment.of("A2", LocalDate.of(2026, 3, 1), "300", "10", ExposureSource.RECORDED));
        // 5000 + 10000 + 3000 = 18000
        assertBd("18000", calculator.totalDose(segs));
    }

    @Test
    void equalRotationSplitsHoursAcrossLeaves() {
        Map<String, BigDecimal> allocation = rotation.equalAllocation(
                new BigDecimal("300"), List.of("P1", "P2", "P3", "P4", "P5", "P6"));
        assertEquals(6, allocation.size());
        allocation.values().forEach(h -> assertBd("50", h));
        BigDecimal sum = allocation.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        assertBd("300", sum);
        // 保持顺序
        assertEquals(List.of("P1", "P2", "P3", "P4", "P5", "P6"), List.copyOf(allocation.keySet()));
    }

    @Test
    void equalRotationRemainderStillSumsExactly() {
        Map<String, BigDecimal> allocation = rotation.equalAllocation(
                new BigDecimal("301"), List.of("P1", "P2", "P3", "P4", "P5", "P6"));
        BigDecimal sum = allocation.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        assertBd("301", sum);
        assertTrue(allocation.values().stream().allMatch(h -> h.signum() > 0), "每页都应分到正小时");
    }

    @Test
    void weightedRotationAllocatesByWeight() {
        Map<String, BigDecimal> weights = Map.of("P1", new BigDecimal("1"), "P2", new BigDecimal("2"));
        Map<String, BigDecimal> allocation = rotation.weightedAllocation(new BigDecimal("300"), weights);
        BigDecimal sum = allocation.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        assertBd("300", sum);
        // 权重大致 1:2（末页兜底残差）
        assertBdNear("100", allocation.get("P1"), "0.01");
        assertBdNear("200", allocation.get("P2"), "0.01");
    }

    @Test
    void rejectsNegativeLuxAndHours() {
        assertThrows(IllegalArgumentException.class, () -> new ExposureSegment(
                "A1", LocalDate.now(), new BigDecimal("-1"), BigDecimal.TEN, ExposureSource.RECORDED));
        assertThrows(IllegalArgumentException.class, () -> rotation.equalAllocation(
                new BigDecimal("-1"), List.of("P1")));
        assertThrows(IllegalArgumentException.class, () -> rotation.equalAllocation(
                BigDecimal.TEN, List.of()));
    }

    private static void assertBdNear(String expected, BigDecimal actual, String tolerance) {
        com.museum.exhibit.test.Assertions.assertBdNear(expected, actual, tolerance);
    }
}
