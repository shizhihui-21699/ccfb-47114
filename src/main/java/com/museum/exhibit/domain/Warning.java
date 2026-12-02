package com.museum.exhibit.domain;

import java.time.LocalDate;

/**
 * 一条预警/告警记录（事件日志，供预警查询与看板使用）。
 */
public record Warning(
        String id,
        WarningLevel level,
        WarningKind kind,
        String subjectId,
        Integer year,
        String message,
        LocalDate date
) {
}
