package com.museum.exhibit.store;

import com.museum.exhibit.domain.Album;
import com.museum.exhibit.domain.AlbumLeaf;
import com.museum.exhibit.domain.Artifact;
import com.museum.exhibit.domain.ContractCheckResult;
import com.museum.exhibit.domain.ExposureAccount;
import com.museum.exhibit.domain.Exhibition;
import com.museum.exhibit.domain.ExternalIlluminanceReport;
import com.museum.exhibit.domain.LoanContract;
import com.museum.exhibit.domain.PolicyConfig;
import com.museum.exhibit.domain.RestRecord;
import com.museum.exhibit.domain.Warning;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 内存仓储（线程安全由上层服务的同步方法保证；集合本身使用 LinkedHashMap 保证可读顺序）。
 * 生产环境可替换为数据库实现，领域服务不依赖具体持久化技术。
 */
public class MuseumStore {

    private final PolicyConfig policy;
    private final Map<String, Artifact> artifacts = new LinkedHashMap<>();
    private final Map<String, Album> albums = new LinkedHashMap<>();
    private final Map<String, AlbumLeaf> leaves = new LinkedHashMap<>();
    private final Map<String, Exhibition> exhibitions = new LinkedHashMap<>();
    private final Map<String, LoanContract> contracts = new LinkedHashMap<>();
    private final Map<String, ExternalIlluminanceReport> reports = new LinkedHashMap<>();
    private final Map<String, ContractCheckResult> latestCheckByContract = new LinkedHashMap<>();
    private final Map<String, RestRecord> restRecords = new LinkedHashMap<>();
    /** subjectId -> (year -> 台账) */
    private final Map<String, Map<Integer, ExposureAccount>> accounts = new LinkedHashMap<>();
    private final List<Warning> warnings = new ArrayList<>();
    private final AtomicLong warningSeq = new AtomicLong(0);

    public MuseumStore(PolicyConfig policy) {
        this.policy = policy;
    }

    public PolicyConfig policy() {
        return policy;
    }

    public Map<String, Artifact> artifacts() {
        return artifacts;
    }

    public Map<String, Album> albums() {
        return albums;
    }

    public Map<String, AlbumLeaf> leaves() {
        return leaves;
    }

    public Map<String, Exhibition> exhibitions() {
        return exhibitions;
    }

    public Map<String, LoanContract> contracts() {
        return contracts;
    }

    public Map<String, ExternalIlluminanceReport> reports() {
        return reports;
    }

    public Map<String, ContractCheckResult> latestCheckByContract() {
        return latestCheckByContract;
    }

    public Map<String, RestRecord> restRecords() {
        return restRecords;
    }

    public Map<String, Map<Integer, ExposureAccount>> accounts() {
        return accounts;
    }

    public List<Warning> warnings() {
        return warnings;
    }

    public String nextWarningId() {
        return "W-" + warningSeq.incrementAndGet();
    }

    /** 取或建某对象某年度台账。 */
    public ExposureAccount account(String subjectId, int year) {
        return accounts.computeIfAbsent(subjectId, k -> new LinkedHashMap<>())
                .computeIfAbsent(year, y -> new ExposureAccount(subjectId, y));
    }

    /** 只读查找台账（不存在返回 null）。 */
    public ExposureAccount findAccount(String subjectId, int year) {
        Map<Integer, ExposureAccount> byYear = accounts.get(subjectId);
        return byYear == null ? null : byYear.get(year);
    }
}
