package com.museum.exhibit.domain;

import java.time.LocalDate;

/**
 * 超限文物的入库休养记录。{@code eligibleDate} = 触发日 + 规定休养年限；
 * 在该日期之前（不含当天）不得安排展出；当天即“休息够规定年限”，可以再展。
 */
public record RestRecord(
        String subjectId,
        LocalDate triggeredDate,
        int requiredYears,
        LocalDate eligibleDate,
        String reason
) {
    /** 在 {@code date} 当天休养是否已满（含满期当日）。 */
    public boolean satisfiedOn(LocalDate date) {
        return !date.isBefore(eligibleDate);
    }

    /** 距离可再展还剩的完整年数（仅用于展示）；已满返回 0。 */
    public int remainingYearsOn(LocalDate date) {
        if (satisfiedOn(date)) {
            return 0;
        }
        long years = java.time.temporal.ChronoUnit.YEARS.between(date, eligibleDate);
        return (int) Math.max(0, years);
    }
}
