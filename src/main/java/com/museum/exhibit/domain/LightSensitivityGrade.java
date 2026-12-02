package com.museum.exhibit.domain;

import java.math.BigDecimal;

/**
 * 文物对光敏感分级与行业常见光照限值。
 *
 * <p>照度分级依据 GB/T 23863-2009《博物馆照明设计规范》中展品面照度的三档划分：
 * 对光特别敏感 ≤ 50 lx、对光敏感 ≤ 150 lx、对光不敏感 ≤ 300 lx。</p>
 *
 * <p>年累计受光量（照度·小时，lx·h）采用文物预防性保护行业常用的剂量控制参考值：
 * 特别敏感的纸本书画、织绣按 50 lx × 每日开放 8h × 每年约 300 个开放日
 * ≈ 120 000 lx·h/年控制；敏感类（油画、漆器等）参考 600 000 lx·h/年；
 * 不敏感类通常只控照度、不设年度剂量硬上限。具体馆内可在 {@link PolicyConfig}
 * 与本枚举的默认值基础上按馆规调整。</p>
 */
public enum LightSensitivityGrade {

    /** 对光特别敏感：纸本书画、卷轴册页、手稿文献、水彩素描、拓片、邮票照片、皮毛、织绣刺绣。 */
    PAPER_TEXTILE("对光特别敏感", 50, 120_000L,
            "纸本书画、卷轴、册页（各开）、手稿文献、水彩、素描、拓片、邮票、照片、皮毛，以及丝/毛/棉麻织物与织绣刺绣"),

    /** 对光敏感：油画、丙烯、漆器、染色皮革、骨角器、竹木器。 */
    LIGHT_SENSITIVE("对光敏感", 150, 600_000L,
            "油画、丙烯画、漆器、染色皮革、骨制品、角制品、竹木器"),

    /** 对光不敏感：陶瓷、青铜、玉石、玻璃、石材、金银器。 */
    LIGHT_INSENSITIVE("对光不敏感", 300, null,
            "陶瓷、青铜器、金银器、玉石、玻璃、石材");

    private final String label;
    private final int maxCaseIlluminanceLux;
    private final Long annualLimitLuxHours;
    private final String typicalCategories;

    LightSensitivityGrade(String label, int maxCaseIlluminanceLux, Long annualLimitLuxHours,
                           String typicalCategories) {
        this.label = label;
        this.maxCaseIlluminanceLux = maxCaseIlluminanceLux;
        this.annualLimitLuxHours = annualLimitLuxHours;
        this.typicalCategories = typicalCategories;
    }

    public String label() {
        return label;
    }

    /** 展柜/展品面允许的最大照度（lx）。 */
    public int maxCaseIlluminanceLux() {
        return maxCaseIlluminanceLux;
    }

    /** 每年累计受光量上限（lx·h）；{@code null} 表示该分级不设年度剂量硬上限。 */
    public BigDecimal annualLimitLuxHours() {
        return annualLimitLuxHours == null ? null : BigDecimal.valueOf(annualLimitLuxHours);
    }

    public boolean annualCapEnforced() {
        return annualLimitLuxHours != null;
    }

    public String typicalCategories() {
        return typicalCategories;
    }

    /** 按枚举名（如 PAPER_TEXTILE）或中文标签解析，失败返回 {@code null}。 */
    public static LightSensitivityGrade parseLenient(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        String t = text.trim();
        for (LightSensitivityGrade g : values()) {
            if (g.name().equalsIgnoreCase(t) || g.label.equals(t)) {
                return g;
            }
        }
        return null;
    }
}
