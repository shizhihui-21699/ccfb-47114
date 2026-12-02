package com.museum.exhibit.domain;

/** 文物在展陈流转中的状态。 */
public enum ArtifactStatus {
    /** 在库（含展览结束回库），可以排展。 */
    IN_STORAGE("在库"),
    /** 展出中（含本馆展与外馆借展）。 */
    ON_EXHIBITION("展出中"),
    /** 累计受光超限，强制入库休养，休养年限未满前不得再展。 */
    REST_REQUIRED("强制休养");

    private final String label;

    ArtifactStatus(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
