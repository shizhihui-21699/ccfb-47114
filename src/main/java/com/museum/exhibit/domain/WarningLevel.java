package com.museum.exhibit.domain;

/** 预警级别。 */
public enum WarningLevel {
    /** 提示（如计划排程接近上限）。 */
    INFO("提示"),
    /** 提前预警：年度累计达到预警比例（默认 80%）。 */
    WARNING("预警"),
    /** 严重：已达到/超过年度上限，或合同照度核对不合格，或触发强制休养。 */
    CRITICAL("严重");

    private final String label;

    WarningLevel(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
