package com.museum.exhibit.domain;

import java.util.List;

/** 排展预演结果：是否可行、逐对象逐年度预测、预警信息与阻断原因。 */
public record PlanResult(
        String exhibitionId,
        boolean feasible,
        List<SubjectPlanLine> lines,
        List<String> warnings,
        List<String> blockers
) {
    public static PlanResult feasible(String id, List<SubjectPlanLine> lines, List<String> warnings) {
        return new PlanResult(id, true, List.copyOf(lines), List.copyOf(warnings), List.of());
    }

    public static PlanResult blocked(String id, List<SubjectPlanLine> lines,
                                     List<String> warnings, List<String> blockers) {
        return new PlanResult(id, false, List.copyOf(lines), List.copyOf(warnings), List.copyOf(blockers));
    }
}
