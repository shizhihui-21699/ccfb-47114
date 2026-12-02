package com.museum.exhibit.domain;

/** 展览状态机：计划 → 展出中 → 已结束；任意未开始状态可取消。 */
public enum ExhibitionStatus {
    PLANNED("已排期"),
    ONGOING("展出中"),
    COMPLETED("已结束"),
    CANCELLED("已取消");

    private final String label;

    ExhibitionStatus(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
