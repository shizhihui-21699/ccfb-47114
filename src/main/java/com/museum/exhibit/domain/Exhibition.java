package com.museum.exhibit.domain;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * 一次出展记录（本馆展或外馆借展）。一场展览包含若干 {@link ExposureSegment}，
 * 结束结算时把各段受光量写入对应计量对象、对应年度的台账。
 */
public class Exhibition {

    private final String id;
    private final String title;
    private final String venueName;
    private final VenueType venueType;
    private final LocalDate startDate;
    private final LocalDate endDate;
    private final String loanContractId;
    private final LocalDate createdAt;

    private final List<ExposureSegment> segments = new ArrayList<>();
    private ExhibitionStatus status = ExhibitionStatus.PLANNED;
    private LocalDate completedAt;

    public Exhibition(String id, String title, String venueName, VenueType venueType,
                      LocalDate startDate, LocalDate endDate, String loanContractId,
                      LocalDate createdAt) {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("展览 id 不能为空");
        }
        if (title == null || title.isBlank()) {
            throw new IllegalArgumentException("展览标题不能为空");
        }
        this.id = id;
        this.title = title;
        this.venueName = venueName == null ? "" : venueName;
        this.venueType = venueType == null ? VenueType.LOCAL : venueType;
        this.startDate = startDate;
        this.endDate = endDate;
        this.loanContractId = loanContractId;
        this.createdAt = createdAt == null ? LocalDate.now() : createdAt;
        if (startDate != null && endDate != null && endDate.isBefore(startDate)) {
            throw new IllegalArgumentException("展期结束日期不能早于开始日期");
        }
    }

    public void addSegment(ExposureSegment segment) {
        segments.add(segment);
    }

    public void replaceSegments(List<ExposureSegment> newSegments) {
        this.segments.clear();
        this.segments.addAll(newSegments);
    }

    public void start() {
        if (status != ExhibitionStatus.PLANNED) {
            throw new IllegalStateException("只有已排期展览可以开始，当前状态: " + status);
        }
        this.status = ExhibitionStatus.ONGOING;
    }

    public void complete(LocalDate completedDate) {
        if (status != ExhibitionStatus.ONGOING && status != ExhibitionStatus.PLANNED) {
            throw new IllegalStateException("只有排期/展出中的展览可以结算，当前状态: " + status);
        }
        if (segments.isEmpty()) {
            throw new IllegalStateException("展览 " + id + " 没有任何受光计量段，无法结算");
        }
        this.status = ExhibitionStatus.COMPLETED;
        this.completedAt = completedDate;
    }

    public void cancel() {
        if (status == ExhibitionStatus.COMPLETED || status == ExhibitionStatus.CANCELLED) {
            throw new IllegalStateException("展览已结束，不能取消: " + status);
        }
        this.status = ExhibitionStatus.CANCELLED;
    }

    public String id() {
        return id;
    }

    public String title() {
        return title;
    }

    public String venueName() {
        return venueName;
    }

    public VenueType venueType() {
        return venueType;
    }

    public LocalDate startDate() {
        return startDate;
    }

    public LocalDate endDate() {
        return endDate;
    }

    public String loanContractId() {
        return loanContractId;
    }

    public LocalDate createdAt() {
        return createdAt;
    }

    public List<ExposureSegment> segments() {
        return List.copyOf(segments);
    }

    public ExhibitionStatus status() {
        return status;
    }

    public LocalDate completedAt() {
        return completedAt;
    }

    public boolean isLoan() {
        return venueType == VenueType.LOAN_EXTERNAL;
    }
}
