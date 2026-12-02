package com.museum.exhibit.time;

import java.time.LocalDate;

/** 时钟抽象：领域逻辑不直接调用 {@link LocalDate#now()}，便于确定性测试休养年限边界。 */
@FunctionalInterface
public interface TimeProvider {
    LocalDate today();

    static TimeProvider system() {
        return LocalDate::now;
    }
}
