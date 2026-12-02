package com.museum.exhibit.domain;

/** 预警/告警类型。 */
public enum WarningKind {
    /** 年度累计受光接近上限（默认 ≥80%）。 */
    EXPOSURE_NEAR_LIMIT,
    /** 年度累计受光达到或超过上限。 */
    EXPOSURE_OVER_LIMIT,
    /** 超限后进入强制休养。 */
    REST_REQUIRED,
    /** 外馆报送照度与借展合同约定不符。 */
    CONTRACT_ILLUMINANCE_MISMATCH,
    /** 排展预测将超过年度上限。 */
    PLAN_PROJECTED_OVER_LIMIT,
    /** 排展预测接近年度上限。 */
    PLAN_PROJECTED_NEAR_LIMIT
}
