package com.museum.exhibit.domain;

/** 展出场地方类型：本馆展出或借给外馆（借展）。借展展期同样计入文物年度受光。 */
public enum VenueType {
    LOCAL("本馆展出"),
    LOAN_EXTERNAL("外馆借展");

    private final String label;

    VenueType(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    public static VenueType parseLenient(String text) {
        if (text == null || text.isBlank()) {
            return LOCAL;
        }
        String t = text.trim();
        for (VenueType v : values()) {
            if (v.name().equalsIgnoreCase(t) || v.label.equals(t)) {
                return v;
            }
        }
        if (t.contains("外") || t.contains("借") || t.toLowerCase().contains("loan")
                || t.toLowerCase().contains("external")) {
            return LOAN_EXTERNAL;
        }
        return LOCAL;
    }
}
