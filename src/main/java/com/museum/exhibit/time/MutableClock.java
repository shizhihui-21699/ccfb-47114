package com.museum.exhibit.time;

import java.time.LocalDate;

/** 可手动推进的时钟，用于验证“休息满规定年限”的边界（含满期当日）。 */
public class MutableClock implements TimeProvider {

    private LocalDate today;

    public MutableClock(LocalDate initial) {
        if (initial == null) {
            throw new IllegalArgumentException("初始日期不能为空");
        }
        this.today = initial;
    }

    public static MutableClock of(int year, int month, int day) {
        return new MutableClock(LocalDate.of(year, month, day));
    }

    @Override
    public LocalDate today() {
        return today;
    }

    public void set(LocalDate date) {
        this.today = date;
    }

    public void advanceDays(long days) {
        this.today = today.plusDays(days);
    }

    public void advanceYears(long years) {
        this.today = today.plusYears(years);
    }
}
