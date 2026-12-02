package com.museum.exhibit.domain;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * 某计量对象在某一自然年度的受光台账：累计受光量与逐笔明细。
 */
public class ExposureAccount {

    private final String subjectId;
    private final int year;
    private BigDecimal accumulatedLuxHours = BigDecimal.ZERO;
    private final List<PostedExposure> postings = new ArrayList<>();

    public ExposureAccount(String subjectId, int year) {
        this.subjectId = subjectId;
        this.year = year;
    }

    /** 过账一条受光段，累加 lx·h。 */
    public PostedExposure post(ExposureSegment segment, String exhibitionId) {
        if (segment.year() != year) {
            throw new IllegalArgumentException(
                    "年度台账不匹配: 台账 " + year + "，段日期归属 " + segment.year());
        }
        PostedExposure posted = PostedExposure.from(segment, exhibitionId);
        postings.add(posted);
        accumulatedLuxHours = accumulatedLuxHours.add(posted.doseLuxHours());
        return posted;
    }

    public String subjectId() {
        return subjectId;
    }

    public int year() {
        return year;
    }

    public BigDecimal accumulatedLuxHours() {
        return accumulatedLuxHours;
    }

    public List<PostedExposure> postings() {
        return List.copyOf(postings);
    }
}
