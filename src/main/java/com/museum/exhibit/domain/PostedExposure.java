package com.museum.exhibit.domain;

import java.math.BigDecimal;
import java.time.LocalDate;

/** 一条已入账的受光明细（某次展览结算写入）。 */
public record PostedExposure(
        String exhibitionId,
        LocalDate date,
        BigDecimal lux,
        BigDecimal openHours,
        BigDecimal doseLuxHours,
        ExposureSource source
) {
    public static PostedExposure from(ExposureSegment segment, String exhibitionId) {
        return new PostedExposure(exhibitionId, segment.date(), segment.lux(),
                segment.openHours(), segment.doseLuxHours(), segment.source());
    }
}
