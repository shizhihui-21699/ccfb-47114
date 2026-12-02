package com.museum.exhibit.domain;

/** 受光数据来源，用于区分计划值、本馆记录、外馆报送与历史导入。 */
public enum ExposureSource {
    /** 排展时的计划/估算照度与小时数。 */
    PLANNED("计划估算"),
    /** 本馆展柜实测/展期记录的照度与开放小时。 */
    RECORDED("本馆记录"),
    /** 外馆借展方报送的展柜照度（经合同核对后采用）。 */
    EXTERNAL_REPORT("外馆报送"),
    /** 历史台账/旧系统导入。 */
    HISTORICAL("历史导入");

    private final String label;

    ExposureSource(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
