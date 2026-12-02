package com.museum.exhibit.domain;

import java.math.BigDecimal;
import java.util.List;

/**
 * 排展预演中单个计量对象、单个年度的预测行。
 *
 * @param posted            已结算台账累计
 * @param committedOther    其他已排期/展出中展览已承诺的受光量
 * @param thisPlan          本次计划新增受光量
 * @param projected         预测合计
 * @param cap               年度上限（null 表示该分级不设硬上限）
 * @param usageRatio        预测用量比例（无上限为 null）
 * @param blocked           是否构成硬阻断（休养中或预测超上限）
 * @param notes             提示/阻断说明
 */
public record SubjectPlanLine(
        String subjectId,
        String subjectName,
        int year,
        BigDecimal posted,
        BigDecimal committedOther,
        BigDecimal thisPlan,
        BigDecimal projected,
        BigDecimal cap,
        BigDecimal usageRatio,
        boolean blocked,
        List<String> notes
) {
}
