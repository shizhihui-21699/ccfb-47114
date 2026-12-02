package com.museum.exhibit.web;

import com.museum.exhibit.domain.Artifact;
import com.museum.exhibit.domain.Album;
import com.museum.exhibit.domain.AlbumLeaf;
import com.museum.exhibit.domain.ContractCheckResult;
import com.museum.exhibit.domain.Exhibition;
import com.museum.exhibit.domain.ExternalIlluminanceReport;
import com.museum.exhibit.domain.LightItem;
import com.museum.exhibit.domain.LightSensitivityGrade;
import com.museum.exhibit.domain.LoanContract;
import com.museum.exhibit.domain.PlanResult;
import com.museum.exhibit.domain.ReadingCheck;
import com.museum.exhibit.domain.RestRecord;
import com.museum.exhibit.domain.SubjectPlanLine;
import com.museum.exhibit.domain.UsageStatus;
import com.museum.exhibit.domain.Warning;
import com.museum.exhibit.service.MuseumExhibitService;

import java.util.LinkedHashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** 领域对象 → HTTP JSON 视图（Map 结构）。 */
final class Views {

    private Views() {
    }

    static Map<String, Object> grade(LightSensitivityGrade g) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("code", g.name());
        m.put("label", g.label());
        m.put("maxCaseIlluminanceLux", g.maxCaseIlluminanceLux());
        m.put("annualLimitLuxHours", g.annualLimitLuxHours());
        m.put("annualCapEnforced", g.annualCapEnforced());
        m.put("typicalCategories", g.typicalCategories());
        return m;
    }

    static Map<String, Object> subject(LightItem item) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", item.id());
        m.put("name", item.name());
        m.put("displayName", item.displayName());
        m.put("type", item instanceof AlbumLeaf ? "ALBUM_LEAF" : "ARTIFACT");
        if (item instanceof Artifact a) {
            m.put("category", a.category());
            m.put("collectionNo", a.collectionNo());
        }
        if (item instanceof AlbumLeaf leaf) {
            m.put("albumId", leaf.albumId());
            m.put("albumName", leaf.albumName());
            m.put("pageNo", leaf.pageNo());
        }
        m.put("grade", grade(item.grade()));
        m.put("status", item.status().name());
        m.put("statusLabel", item.status().label());
        return m;
    }

    static Map<String, Object> album(Album album) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", album.id());
        m.put("name", album.name());
        m.put("category", album.category());
        List<Object> leaves = new ArrayList<>();
        for (AlbumLeaf leaf : album.leaves()) {
            leaves.add(subject(leaf));
        }
        m.put("leaves", leaves);
        return m;
    }

    static Map<String, Object> usage(UsageStatus u) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("subjectId", u.subjectId());
        m.put("subjectName", u.subjectName());
        m.put("year", u.year());
        m.put("grade", u.grade().name());
        m.put("accumulatedLuxHours", u.accumulatedLuxHours());
        m.put("annualLimitLuxHours", u.annualLimitLuxHours());
        m.put("usageRatio", u.usageRatio());
        m.put("capEnforced", u.capEnforced());
        m.put("nearLimit", u.nearLimit());
        m.put("atOrOverLimit", u.atOrOverLimit());
        m.put("level", u.level().name());
        return m;
    }

    static Map<String, Object> rest(RestRecord r, MuseumExhibitService svc) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("subjectId", r.subjectId());
        m.put("triggeredDate", r.triggeredDate().toString());
        m.put("requiredYears", r.requiredYears());
        m.put("eligibleDate", r.eligibleDate().toString());
        m.put("satisfiedToday", r.satisfiedOn(svc.today()));
        m.put("today", svc.today().toString());
        m.put("reason", r.reason());
        return m;
    }

    static Map<String, Object> warning(Warning w) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", w.id());
        m.put("level", w.level().name());
        m.put("kind", w.kind().name());
        m.put("subjectId", w.subjectId());
        m.put("year", w.year());
        m.put("message", w.message());
        m.put("date", w.date().toString());
        return m;
    }

    static Map<String, Object> exhibition(Exhibition e) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", e.id());
        m.put("title", e.title());
        m.put("venueName", e.venueName());
        m.put("venueType", e.venueType().name());
        m.put("venueTypeLabel", e.venueType().label());
        m.put("startDate", e.startDate() == null ? null : e.startDate().toString());
        m.put("endDate", e.endDate() == null ? null : e.endDate().toString());
        m.put("loanContractId", e.loanContractId());
        m.put("status", e.status().name());
        m.put("statusLabel", e.status().label());
        m.put("completedAt", e.completedAt() == null ? null : e.completedAt().toString());
        List<Object> segs = new ArrayList<>();
        e.segments().forEach(s -> {
            Map<String, Object> sm = new LinkedHashMap<>();
            sm.put("subjectId", s.subjectId());
            sm.put("date", s.date().toString());
            sm.put("lux", s.lux());
            sm.put("openHours", s.openHours());
            sm.put("doseLuxHours", s.doseLuxHours());
            sm.put("source", s.source().name());
            segs.add(sm);
        });
        m.put("segments", segs);
        return m;
    }

    static Map<String, Object> contract(LoanContract c) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", c.id());
        m.put("exhibitionId", c.exhibitionId());
        m.put("externalVenue", c.externalVenue());
        m.put("agreedLux", c.agreedLux());
        m.put("tolerancePercent", c.tolerancePercent());
        m.put("allowedLimitLux", c.allowedLimit());
        m.put("startDate", c.startDate() == null ? null : c.startDate().toString());
        m.put("endDate", c.endDate() == null ? null : c.endDate().toString());
        m.put("subjectIds", c.subjectIds());
        return m;
    }

    static Map<String, Object> report(ExternalIlluminanceReport r) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", r.id());
        m.put("contractId", r.contractId());
        m.put("reportedAt", r.reportedAt().toString());
        m.put("readingsLux", r.readingsLux());
        m.put("maxLux", r.maxLux());
        m.put("minLux", r.minLux());
        m.put("averageLux", r.averageLux());
        return m;
    }

    static Map<String, Object> check(ContractCheckResult r) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("contractId", r.contractId());
        m.put("reportId", r.reportId());
        m.put("withinContract", r.withinContract());
        m.put("agreedLux", r.agreedLux());
        m.put("tolerancePercent", r.tolerancePercent());
        m.put("allowedLimitLux", r.allowedLimit());
        m.put("maxReportedLux", r.maxReportedLux());
        m.put("averageReportedLux", r.averageReportedLux());
        m.put("maxDeviationPercent", r.maxDeviationPercent());
        List<Object> readings = new ArrayList<>();
        for (ReadingCheck rc : r.readings()) {
            Map<String, Object> rm = new LinkedHashMap<>();
            rm.put("index", rc.index());
            rm.put("reportedLux", rc.reportedLux());
            rm.put("allowedLimitLux", rc.allowedLimit());
            rm.put("within", rc.within());
            readings.add(rm);
        }
        m.put("readings", readings);
        m.put("violations", r.violations());
        m.put("checkedAt", r.checkedAt().toString());
        return m;
    }

    static Map<String, Object> plan(PlanResult p) {        Map<String, Object> m = new LinkedHashMap<>();
        m.put("exhibitionId", p.exhibitionId());
        m.put("feasible", p.feasible());
        List<Object> lines = new ArrayList<>();
        for (SubjectPlanLine l : p.lines()) {
            Map<String, Object> lm = new LinkedHashMap<>();
            lm.put("subjectId", l.subjectId());
            lm.put("subjectName", l.subjectName());
            lm.put("year", l.year());
            lm.put("posted", l.posted());
            lm.put("committedOther", l.committedOther());
            lm.put("thisPlan", l.thisPlan());
            lm.put("projected", l.projected());
            lm.put("cap", l.cap());
            lm.put("usageRatio", l.usageRatio());
            lm.put("blocked", l.blocked());
            lm.put("notes", l.notes());
            lines.add(lm);
        }
        m.put("lines", lines);
        m.put("warnings", p.warnings());
        m.put("blockers", p.blockers());
        return m;
    }
}
