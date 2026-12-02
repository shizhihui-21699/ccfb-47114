package com.museum.exhibit.domain;

import java.util.List;

/**
 * 排展被业务规则阻断：对象处于强制休养期，或排期后预计年度受光将超过上限。
 * 携带全部阻断原因，便于调用方一次性展示。
 */
public class PlanningRejectedException extends MuseumBusinessException {

    private static final long serialVersionUID = 1L;
    private final transient List<String> blockers;

    public PlanningRejectedException(List<String> blockers) {
        super("排展被拒绝: " + String.join("；", blockers));
        this.blockers = List.copyOf(blockers);
    }

    public List<String> blockers() {
        return blockers;
    }
}
