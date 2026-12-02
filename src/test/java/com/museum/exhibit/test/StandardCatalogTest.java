package com.museum.exhibit.test;

import com.museum.exhibit.domain.CategoryRegistry;
import com.museum.exhibit.domain.LightSensitivityGrade;
import com.museum.exhibit.domain.PolicyConfig;

import java.math.BigDecimal;

import static com.museum.exhibit.test.Assertions.assertBd;
import static com.museum.exhibit.test.Assertions.assertEquals;
import static com.museum.exhibit.test.Assertions.assertNull;
import static com.museum.exhibit.test.Assertions.assertTrue;

class StandardCatalogTest {

    @Test
    void industryGradesMatchCommonClassification() {
        assertEquals(50, LightSensitivityGrade.PAPER_TEXTILE.maxCaseIlluminanceLux());
        assertBd("120000", LightSensitivityGrade.PAPER_TEXTILE.annualLimitLuxHours());

        assertEquals(150, LightSensitivityGrade.LIGHT_SENSITIVE.maxCaseIlluminanceLux());
        assertBd("600000", LightSensitivityGrade.LIGHT_SENSITIVE.annualLimitLuxHours());

        assertEquals(300, LightSensitivityGrade.LIGHT_INSENSITIVE.maxCaseIlluminanceLux());
        assertNull(LightSensitivityGrade.LIGHT_INSENSITIVE.annualLimitLuxHours());
        assertTrue(!LightSensitivityGrade.LIGHT_INSENSITIVE.annualCapEnforced());
    }

    @Test
    void categoriesMapToGrades() {
        assertEquals(LightSensitivityGrade.PAPER_TEXTILE,
                CategoryRegistry.resolve("纸本设色《秋山行旅图》轴", null));
        assertEquals(LightSensitivityGrade.PAPER_TEXTILE,
                CategoryRegistry.resolve("清代石青地绣云龙纹袍（织绣）", null));
        assertEquals(LightSensitivityGrade.PAPER_TEXTILE,
                CategoryRegistry.resolve("《花卉册》十二开 册页", null));
        assertEquals(LightSensitivityGrade.PAPER_TEXTILE,
                CategoryRegistry.resolve("手稿文献", null));
        // “油画”含“画”字，但必须优先归入对光敏感档
        assertEquals(LightSensitivityGrade.LIGHT_SENSITIVE,
                CategoryRegistry.resolve("布面油画", null));
        assertEquals(LightSensitivityGrade.LIGHT_SENSITIVE,
                CategoryRegistry.resolve("漆器", null));
        assertEquals(LightSensitivityGrade.LIGHT_INSENSITIVE,
                CategoryRegistry.resolve("青铜鼎", null));
        assertEquals(LightSensitivityGrade.LIGHT_INSENSITIVE,
                CategoryRegistry.resolve("青瓷", null));
    }

    @Test
    void explicitGradeOverridesCategory() {
        assertEquals(LightSensitivityGrade.LIGHT_INSENSITIVE,
                CategoryRegistry.resolve("纸本书画", LightSensitivityGrade.LIGHT_INSENSITIVE));
    }

    @Test
    void parseGradeByEnumOrChineseLabel() {
        assertEquals(LightSensitivityGrade.PAPER_TEXTILE,
                LightSensitivityGrade.parseLenient("PAPER_TEXTILE"));
        assertEquals(LightSensitivityGrade.PAPER_TEXTILE,
                LightSensitivityGrade.parseLenient("对光特别敏感"));
        assertNull(LightSensitivityGrade.parseLenient("不存在"));
        assertNull(LightSensitivityGrade.parseLenient(null));
    }

    @Test
    void policyThresholdsAndContractTolerance() {
        PolicyConfig policy = PolicyConfig.defaults();
        assertBd("96000", policy.warningThreshold(new BigDecimal("120000")));
        assertBd("50", policy.contractAllowedLimit(new BigDecimal("50")));

        PolicyConfig tolerant = new PolicyConfig(new BigDecimal("0.80"), new BigDecimal("10"), 3, true);
        assertBd("55.000000", tolerant.contractAllowedLimit(new BigDecimal("50")));
        assertEquals(3, policy.restYearsAfterOverLimit());
    }

    @Test
    void policyRejectsBadRatio() {
        com.museum.exhibit.test.Assertions.assertThrows(IllegalArgumentException.class,
                () -> new PolicyConfig(new BigDecimal("1.5"), BigDecimal.ZERO, 3, true));
    }
}
