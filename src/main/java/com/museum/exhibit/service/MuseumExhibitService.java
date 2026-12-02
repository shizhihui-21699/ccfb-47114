package com.museum.exhibit.service;

import com.museum.exhibit.calc.ExposureCalculator;
import com.museum.exhibit.domain.Artifact;
import com.museum.exhibit.domain.Album;
import com.museum.exhibit.domain.AlbumLeaf;
import com.museum.exhibit.domain.ArtifactStatus;
import com.museum.exhibit.domain.CategoryRegistry;
import com.museum.exhibit.domain.ContractCheckResult;
import com.museum.exhibit.domain.ExposureAccount;
import com.museum.exhibit.domain.ExposureSegment;
import com.museum.exhibit.domain.ExposureSource;
import com.museum.exhibit.domain.Exhibition;
import com.museum.exhibit.domain.ExhibitionStatus;
import com.museum.exhibit.domain.ExternalIlluminanceReport;
import com.museum.exhibit.domain.LightItem;
import com.museum.exhibit.domain.LightSensitivityGrade;
import com.museum.exhibit.domain.LoanContract;
import com.museum.exhibit.domain.NotFoundException;
import com.museum.exhibit.domain.PlanResult;
import com.museum.exhibit.domain.PolicyConfig;
import com.museum.exhibit.domain.PlanningRejectedException;
import com.museum.exhibit.domain.RestRecord;
import com.museum.exhibit.domain.SubjectPlanLine;
import com.museum.exhibit.domain.UsageStatus;
import com.museum.exhibit.domain.ValidationException;
import com.museum.exhibit.domain.VenueType;
import com.museum.exhibit.domain.Warning;
import com.museum.exhibit.domain.WarningKind;
import com.museum.exhibit.domain.WarningLevel;
import com.museum.exhibit.store.MuseumStore;
import com.museum.exhibit.time.TimeProvider;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 文物出展受光管理应用服务（门面）：藏品/册页登记、排展预演与校验、
 * 展览生命周期结算、年度受光台账、超限休养、预警、借展合同照度核对。
 *
 * <p>所有可变操作在同一把服务锁内串行，配合内存仓储即可安全支撑 HTTP 调用；
 * 领域规则不依赖 Spring/数据库，可直接在测试与 CLI 中使用。</p>
 */
public class MuseumExhibitService {

    private final MuseumStore store;
    private final TimeProvider clock;
    private final ExposureCalculator calculator = new ExposureCalculator();
    private final LoanReconciler loanReconciler = new LoanReconciler();

    public MuseumExhibitService() {
        this(PolicyConfig.defaults(), TimeProvider.system());
    }

    public MuseumExhibitService(PolicyConfig policy, TimeProvider clock) {
        this.store = new MuseumStore(policy);
        this.clock = clock == null ? TimeProvider.system() : clock;
    }

    /** 测试/装配用：直接注入仓储与时钟。 */
    public MuseumExhibitService(MuseumStore store, TimeProvider clock) {
        this.store = store;
        this.clock = clock == null ? TimeProvider.system() : clock;
    }

    public MuseumStore store() {
        return store;
    }

    public PolicyConfig policy() {
        return store.policy();
    }

    public LocalDate today() {
        return clock.today();
    }

    public ExposureCalculator calculator() {
        return calculator;
    }

    // ------------------------------------------------------------------
    // 命令对象
    // ------------------------------------------------------------------

    public record RegisterArtifactCommand(String id, String name, String category, String grade) {
    }

    public record LeafCommand(String id, String name) {
    }

    public record RegisterAlbumCommand(String id, String name, String category, List<LeafCommand> leaves) {
    }

    public record SegmentCommand(String subjectId, LocalDate date, BigDecimal lux,
                                 BigDecimal openHours, String source) {
    }

    public record ScheduleExhibitionCommand(
            String id, String title, String venueName, String venueType,
            LocalDate startDate, LocalDate endDate, String loanContractId,
            List<SegmentCommand> segments) {
    }

    public record ContractCommand(
            String id, String exhibitionId, String externalVenue, BigDecimal agreedLux,
            BigDecimal tolerancePercent, LocalDate startDate, LocalDate endDate,
            List<String> subjectIds) {
    }

    public record ReportCommand(String id, String contractId, LocalDate reportedAt,
                                List<BigDecimal> readings) {
    }

    // ------------------------------------------------------------------
    // 藏品/册页登记
    // ------------------------------------------------------------------

    public synchronized Artifact registerArtifact(String id, String name, String category) {
        return registerArtifact(new RegisterArtifactCommand(id, name, category, null));
    }

    public synchronized Artifact registerArtifact(RegisterArtifactCommand cmd) {
        if (cmd == null) {
            throw new ValidationException("登记命令不能为空");
        }
        String id = requireText(cmd.id(), "文物编号");
        String name = requireText(cmd.name(), "文物名称");
        if (store.artifacts().containsKey(id)) {
            throw new ValidationException("文物编号已存在: " + id);
        }
        LightSensitivityGrade explicit = LightSensitivityGrade.parseLenient(cmd.grade());
        LightSensitivityGrade grade = CategoryRegistry.resolve(cmd.category(), explicit);
        Artifact artifact = new Artifact(id, name, cmd.category(), grade);
        store.artifacts().put(id, artifact);
        return artifact;
    }

    public synchronized Album registerAlbum(RegisterAlbumCommand cmd) {
        if (cmd == null) {
            throw new ValidationException("册页登记命令不能为空");
        }
        String id = requireText(cmd.id(), "册页编号");
        String name = requireText(cmd.name(), "册页名称");
        if (store.albums().containsKey(id)) {
            throw new ValidationException("册页编号已存在: " + id);
        }
        if (cmd.leaves() == null || cmd.leaves().isEmpty()) {
            throw new ValidationException("册页至少需要一开页");
        }
        LightSensitivityGrade grade = CategoryRegistry.resolve(cmd.category(), null);
        Album album = new Album(id, name, cmd.category());
        Set<String> leafIds = new LinkedHashSet<>();
        int pageNo = 0;
        for (LeafCommand leaf : cmd.leaves()) {
            if (leaf == null) {
                throw new ValidationException("页命令不能为空");
            }
            String leafId = requireText(leaf.id(), "页编号");
            if (!leafIds.add(leafId)) {
                throw new ValidationException("册页内页编号重复: " + leafId);
            }
            pageNo++;
            AlbumLeaf albumLeaf = album.addLeaf(leafId, leaf.name(), pageNo, grade);
            store.leaves().put(leafId, albumLeaf);
        }
        store.albums().put(id, album);
        return album;
    }

    /** 按 id 查找受光计量对象（单件文物或册页某开）。 */
    public synchronized LightItem subject(String subjectId) {
        Artifact artifact = store.artifacts().get(subjectId);
        if (artifact != null) {
            return artifact;
        }
        AlbumLeaf leaf = store.leaves().get(subjectId);
        if (leaf != null) {
            return leaf;
        }
        throw new NotFoundException("受光计量对象不存在（文物或册页页）: " + subjectId);
    }

    public synchronized Artifact artifact(String id) {
        Artifact a = store.artifacts().get(id);
        if (a == null) {
            throw new NotFoundException("文物不存在: " + id);
        }
        return a;
    }

    public synchronized Album album(String id) {
        Album a = store.albums().get(id);
        if (a == null) {
            throw new NotFoundException("册页不存在: " + id);
        }
        return a;
    }

    // ------------------------------------------------------------------
    // 台账与用量查询
    // ------------------------------------------------------------------

    public synchronized BigDecimal accumulated(String subjectId, int year) {
        ExposureAccount account = store.findAccount(subjectId, year);
        return account == null ? BigDecimal.ZERO : account.accumulatedLuxHours();
    }

    public synchronized UsageStatus usage(String subjectId, int year) {
        LightItem item = subject(subjectId);
        return UsageStatus.of(item, year, accumulated(subjectId, year), policy());
    }

    /** 全部计量对象（单件文物 + 册页各开）在某年度的用量状态。 */
    public synchronized List<UsageStatus> allUsage(int year) {
        List<UsageStatus> result = new ArrayList<>();
        for (Artifact a : store.artifacts().values()) {
            result.add(UsageStatus.of(a, year, accumulated(a.id(), year), policy()));
        }
        for (AlbumLeaf leaf : store.leaves().values()) {
            result.add(UsageStatus.of(leaf, year, accumulated(leaf.id(), year), policy()));
        }
        return result;
    }

    public synchronized RestRecord restRecord(String subjectId) {
        return store.restRecords().get(subjectId);
    }

    /** 当前是否处于强制休养期（以时钟与休养到期日为准，满期当日即解除）。 */
    public synchronized boolean isInRest(String subjectId) {
        RestRecord record = store.restRecords().get(subjectId);
        return record != null && !record.satisfiedOn(clock.today());
    }

    // ------------------------------------------------------------------
    // 排展预演 / 生命周期
    // ------------------------------------------------------------------

    /** 只预演不落库：返回逐对象逐年度预测与阻断/预警。 */
    public synchronized PlanResult planExhibition(ScheduleExhibitionCommand cmd) {
        List<ExposureSegment> segments = toSegments(cmd.segments(), ExposureSource.PLANNED);
        return evaluatePlan(cmd.id(), segments, null);
    }

    /** 排期：校验休养资格与年度额度，通过后落库为 PLANNED。 */
    public synchronized Exhibition scheduleExhibition(ScheduleExhibitionCommand cmd) {
        if (cmd == null) {
            throw new ValidationException("展览命令不能为空");
        }
        String id = requireText(cmd.id(), "展览编号");
        requireText(cmd.title(), "展览标题");
        if (store.exhibitions().containsKey(id)) {
            throw new ValidationException("展览编号已存在: " + id);
        }
        List<ExposureSegment> segments = toSegments(cmd.segments(), ExposureSource.PLANNED);
        if (segments.isEmpty()) {
            throw new ValidationException("展览至少需要一条受光计量段");
        }
        PlanResult plan = evaluatePlan(id, segments, id);
        if (!plan.feasible()) {
            throw new PlanningRejectedException(plan.blockers());
        }

        Exhibition exhibition = new Exhibition(id, cmd.title(), cmd.venueName(),
                VenueType.parseLenient(cmd.venueType()), cmd.startDate(), cmd.endDate(),
                cmd.loanContractId(), clock.today());
        segments.forEach(exhibition::addSegment);
        store.exhibitions().put(id, exhibition);

        // 排期阶段的“接近上限”预测也进入预警事件流
        for (var line : plan.lines()) {
            if (line.cap() != null && !line.blocked()
                    && line.projected().compareTo(policy().warningThreshold(line.cap())) >= 0) {
                addWarning(WarningLevel.WARNING, WarningKind.PLAN_PROJECTED_NEAR_LIMIT,
                        line.subjectId(), line.year(),
                        line.subjectName() + " " + line.year() + " 年排期后预计受光 "
                                + line.projected().stripTrailingZeros().toPlainString()
                                + " lx·h，接近年度上限 " + line.cap().stripTrailingZeros().toPlainString());
            }
        }
        return exhibition;
    }

    public synchronized Exhibition startExhibition(String exhibitionId) {
        Exhibition exhibition = requireExhibition(exhibitionId);
        // 开始前按当前台账/时钟重新校验一次资格
        PlanResult recheck = evaluatePlan(exhibitionId, exhibition.segments(), exhibitionId);
        if (!recheck.feasible()) {
            throw new PlanningRejectedException(recheck.blockers());
        }
        exhibition.start();
        Set<String> subjectIds = distinctSubjects(exhibition.segments());
        for (String sid : subjectIds) {
            LightItem item = subject(sid);
            if (item.status() != ArtifactStatus.REST_REQUIRED) {
                item.status(ArtifactStatus.ON_EXHIBITION);
            }
        }
        return exhibition;
    }

    /** 结算已排期/展出中的展览，按其登记的计量段过账。 */
    public synchronized Exhibition completeExhibition(String exhibitionId) {
        Exhibition exhibition = requireExhibition(exhibitionId);
        return settle(exhibition, exhibition.segments());
    }

    /** 以实际计量段结算（例如展后实测照度/开放小时、外馆报送数据）。 */
    public synchronized Exhibition completeExhibition(String exhibitionId, List<SegmentCommand> actualSegments) {
        Exhibition exhibition = requireExhibition(exhibitionId);
        List<ExposureSegment> segments = toSegments(actualSegments, ExposureSource.RECORDED);
        if (segments.isEmpty()) {
            throw new ValidationException("结算计量段不能为空");
        }
        return settle(exhibition, segments);
    }

    /** 便捷方法：登记并直接结算一场已完成的展览（排期→开始→结算一条龙）。 */
    public synchronized Exhibition recordCompletedExhibition(ScheduleExhibitionCommand cmd) {
        Exhibition exhibition = scheduleExhibition(cmd);
        exhibition.start();
        List<ExposureSegment> actual = toSegments(cmd.segments(), ExposureSource.RECORDED);
        return settle(exhibition, actual);
    }

    public synchronized Exhibition cancelExhibition(String exhibitionId) {
        Exhibition exhibition = requireExhibition(exhibitionId);
        exhibition.cancel();
        // 取消后把相关对象状态从展出中恢复为在库（休养状态不受影响）
        for (String sid : distinctSubjects(exhibition.segments())) {
            LightItem item = subject(sid);
            if (item.status() == ArtifactStatus.ON_EXHIBITION) {
                item.status(ArtifactStatus.IN_STORAGE);
            }
        }
        return exhibition;
    }

    public synchronized Exhibition exhibition(String id) {
        return requireExhibition(id);
    }

    public synchronized List<Exhibition> exhibitions() {
        return List.copyOf(store.exhibitions().values());
    }

    // ------------------------------------------------------------------
    // 借展合同与外馆照度报送核对
    // ------------------------------------------------------------------

    public synchronized LoanContract registerContract(ContractCommand cmd) {
        if (cmd == null) {
            throw new ValidationException("合同命令不能为空");
        }
        String id = requireText(cmd.id(), "合同编号");
        if (store.contracts().containsKey(id)) {
            throw new ValidationException("借展合同编号已存在: " + id);
        }
        if (cmd.agreedLux() == null || cmd.agreedLux().signum() <= 0) {
            throw new ValidationException("合同约定照度必须为正数");
        }
        BigDecimal tolerance = cmd.tolerancePercent() == null
                ? policy().contractTolerancePercent() : cmd.tolerancePercent();
        LoanContract contract = new LoanContract(id, cmd.exhibitionId(), cmd.externalVenue(),
                cmd.agreedLux(), tolerance, cmd.startDate(), cmd.endDate(), cmd.subjectIds());
        store.contracts().put(id, contract);
        return contract;
    }

    /** 接收外馆报送照度并与合同核对；核对不合格产生 CRITICAL 预警。 */
    public synchronized ContractCheckResult submitIlluminanceReport(ReportCommand cmd) {
        if (cmd == null) {
            throw new ValidationException("报送报告命令不能为空");
        }
        String contractId = requireText(cmd.contractId(), "合同编号");
        LoanContract contract = store.contracts().get(contractId);
        if (contract == null) {
            throw new NotFoundException("借展合同不存在: " + contractId);
        }
        String reportId = cmd.id() == null || cmd.id().isBlank()
                ? "RPT-" + System.identityHashCode(cmd) : cmd.id();
        if (store.reports().containsKey(reportId)) {
            throw new ValidationException("照度报告编号已存在: " + reportId);
        }
        ExternalIlluminanceReport report = new ExternalIlluminanceReport(
                reportId, contractId, cmd.reportedAt(), cmd.readings());
        store.reports().put(reportId, report);

        ContractCheckResult result = loanReconciler.reconcile(contract, report, clock.today());
        store.latestCheckByContract().put(contractId, result);

        if (!result.withinContract()) {
            String subjectRef = contract.subjectIds().isEmpty()
                    ? (contract.exhibitionId() == null ? null : contract.exhibitionId())
                    : contract.subjectIds().get(0);
            addWarning(WarningLevel.CRITICAL, WarningKind.CONTRACT_ILLUMINANCE_MISMATCH,
                    subjectRef, clock.today().getYear(),
                    "外馆[" + contract.externalVenue() + "]报送展柜照度与借展合同 " + contractId
                            + " 约定不符：" + String.join("；", result.violations()));
        }
        return result;
    }

    public synchronized ContractCheckResult latestCheck(String contractId) {
        ContractCheckResult result = store.latestCheckByContract().get(contractId);
        if (result == null) {
            throw new NotFoundException("合同 " + contractId + " 暂无照度核对结果");
        }
        return result;
    }

    /**
     * 用外馆报告的平均照度替换借展展览各段照度（保留各页/各段开放小时与日期），
     * 以实际报送数据完成结算；合同核对应先通过/留痕。
     */
    public synchronized Exhibition settleLoanWithReport(String exhibitionId, String reportId) {
        Exhibition exhibition = requireExhibition(exhibitionId);
        ExternalIlluminanceReport report = store.reports().get(reportId);
        if (report == null) {
            throw new NotFoundException("照度报告不存在: " + reportId);
        }
        if (!report.contractId().equals(exhibition.loanContractId())) {
            throw new ValidationException("报告 " + reportId + " 不属于展览 " + exhibitionId + " 的借展合同");
        }
        BigDecimal appliedLux = report.averageLux();
        List<SegmentCommand> actual = new ArrayList<>();
        for (ExposureSegment seg : exhibition.segments()) {
            actual.add(new SegmentCommand(seg.subjectId(), seg.date(), appliedLux,
                    seg.openHours(), ExposureSource.EXTERNAL_REPORT.name()));
        }
        return completeExhibition(exhibitionId, actual);
    }

    // ------------------------------------------------------------------
    // 历史受光导入（也用于把往年/旧系统台账补入）
    // ------------------------------------------------------------------

    /** 直接过账一笔历史/外部受光（无展览实体时使用），随后执行限额与休养评估。 */
    public synchronized UsageStatus recordHistoricalExposure(String subjectId, LocalDate date,
                                                             BigDecimal lux, BigDecimal openHours,
                                                             String reference) {
        LightItem item = subject(subjectId);
        ExposureSegment segment = new ExposureSegment(subjectId, date, lux, openHours,
                ExposureSource.HISTORICAL);
        String ref = reference == null || reference.isBlank() ? "HISTORICAL" : reference;
        store.account(subjectId, segment.year()).post(segment, ref);
        evaluateAfterPosting(item, segment.year());
        return usage(subjectId, segment.year());
    }

    // ------------------------------------------------------------------
    // 预警查询
    // ------------------------------------------------------------------

    public synchronized List<Warning> warnings() {
        return List.copyOf(store.warnings());
    }

    public synchronized List<Warning> warnings(Integer year) {
        if (year == null) {
            return warnings();
        }
        return store.warnings().stream().filter(w -> year.equals(w.year())).toList();
    }

    // ------------------------------------------------------------------
    // 内部规则实现
    // ------------------------------------------------------------------

    /** 排展预演：校验休养资格 + 年度额度（已入账 + 其他已排期承诺 + 本次计划）。 */
    private PlanResult evaluatePlan(String exhibitionId, List<ExposureSegment> planSegments,
                                   String excludeExhibitionId) {
        Map<SubjectYearKey, BigDecimal> thisPlan = new LinkedHashMap<>();
        for (ExposureSegment seg : planSegments) {
            thisPlan.merge(new SubjectYearKey(seg.subjectId(), seg.year()),
                    seg.doseLuxHours(), BigDecimal::add);
        }

        List<SubjectPlanLine> lines = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        List<String> blockers = new ArrayList<>();
        Set<String> restBlockedSubjects = new LinkedHashSet<>();

        // 1) 休养资格（按对象，与年度无关）
        Set<String> subjectIds = new LinkedHashSet<>();
        thisPlan.keySet().forEach(k -> subjectIds.add(k.subjectId()));
        for (String sid : subjectIds) {
            LightItem item = subject(sid);
            RestRecord rest = store.restRecords().get(sid);
            if (rest != null && !rest.satisfiedOn(clock.today())) {
                restBlockedSubjects.add(sid);
                String msg = String.format("%s 因年度受光超限强制休养，需休息 %d 年，至 %s 届满（触发日 %s）；今日 %s 尚未满期，不得安排展出",
                        item.displayName(), rest.requiredYears(), rest.eligibleDate(),
                        rest.triggeredDate(), clock.today());
                blockers.add(msg);
            } else if (rest != null && item.status() == ArtifactStatus.REST_REQUIRED) {
                // 休养期满，惰性恢复在库状态
                item.status(ArtifactStatus.IN_STORAGE);
            }
        }

        // 2) 年度额度预测
        for (Map.Entry<SubjectYearKey, BigDecimal> e : thisPlan.entrySet()) {
            SubjectYearKey key = e.getKey();
            LightItem item = subject(key.subjectId());
            int year = key.year();
            BigDecimal posted = accumulated(key.subjectId(), year);
            BigDecimal committedOther = committedDose(key, excludeExhibitionId);
            BigDecimal planned = e.getValue();
            BigDecimal projected = posted.add(committedOther).add(planned);
            BigDecimal cap = item.grade().annualLimitLuxHours();

            boolean blocked = restBlockedSubjects.contains(key.subjectId());
            List<String> notes = new ArrayList<>();
            if (blocked) {
                notes.add("休养期未届满");
            }

            BigDecimal ratio = null;
            if (cap != null) {
                ratio = projected.divide(cap, 4, RoundingMode.HALF_UP);
                if (!blocked && policy().blockPlanningWhenProjectedOverCap()
                        && projected.compareTo(cap) > 0) {
                    blocked = true;
                    String msg = String.format(
                            "%s %d 年度预计累计受光 %s lx·h，超过年度上限 %s（已结算 %s + 其他已排期 %s + 本次 %s）",
                            item.displayName(), year,
                            fmt(projected), fmt(cap), fmt(posted), fmt(committedOther), fmt(planned));
                    blockers.add(msg);
                    notes.add(msg);
                } else if (projected.compareTo(policy().warningThreshold(cap)) >= 0) {
                    String msg = String.format(
                            "%s %d 年度排期后预计累计 %s lx·h，达上限 %s 的 %s%%，接近上限请提前预警/调整展期",
                            item.displayName(), year, fmt(projected), fmt(cap),
                            ratio.multiply(BigDecimal.valueOf(100)).setScale(1, RoundingMode.HALF_UP).toPlainString());
                    warnings.add(msg);
                    notes.add(msg);
                }
            }
            lines.add(new SubjectPlanLine(key.subjectId(), item.displayName(), year,
                    posted, committedOther, planned, projected, cap, ratio, blocked, notes));
        }

        boolean feasible = blockers.isEmpty();
        return feasible ? PlanResult.feasible(exhibitionId, lines, warnings)
                : PlanResult.blocked(exhibitionId, lines, warnings, blockers);
    }

    /** 统计除指定展览外，PLANNED/ONGOING 展览已承诺的同对象同年度受光量。 */
    private BigDecimal committedDose(SubjectYearKey key, String excludeExhibitionId) {
        BigDecimal sum = BigDecimal.ZERO;
        for (Exhibition ex : store.exhibitions().values()) {
            if (ex.id().equals(excludeExhibitionId)) {
                continue;
            }
            if (ex.status() != ExhibitionStatus.PLANNED && ex.status() != ExhibitionStatus.ONGOING) {
                continue;
            }
            for (ExposureSegment seg : ex.segments()) {
                if (seg.subjectId().equals(key.subjectId()) && seg.year() == key.year()) {
                    sum = sum.add(seg.doseLuxHours());
                }
            }
        }
        return sum;
    }

    /** 结算：先校验对象存在，再完成状态流转、过账、逐对象评估限额/休养/预警。 */
    private Exhibition settle(Exhibition exhibition, List<ExposureSegment> segments) {
        for (ExposureSegment seg : segments) {
            subject(seg.subjectId()); // 尽早失败，避免半结算
        }
        exhibition.complete(clock.today());
        exhibition.replaceSegments(segments);

        Set<SubjectYearKey> affected = new LinkedHashSet<>();
        for (ExposureSegment seg : segments) {
            store.account(seg.subjectId(), seg.year()).post(seg, exhibition.id());
            affected.add(new SubjectYearKey(seg.subjectId(), seg.year()));
        }
        for (SubjectYearKey key : affected) {
            LightItem item = subject(key.subjectId());
            evaluateAfterPosting(item, key.year());
        }
        return exhibition;
    }

    /** 过账后评估某对象某年度：预警 / 达限 / 超限触发休养。 */
    private void evaluateAfterPosting(LightItem item, int year) {
        ExposureAccount account = store.findAccount(item.id(), year);
        BigDecimal total = account == null ? BigDecimal.ZERO : account.accumulatedLuxHours();
        BigDecimal cap = item.grade().annualLimitLuxHours();

        if (cap == null) {
            if (item.status() == ArtifactStatus.ON_EXHIBITION) {
                item.status(ArtifactStatus.IN_STORAGE);
            }
            return;
        }

        BigDecimal ratioPercent = total.multiply(BigDecimal.valueOf(100))
                .divide(cap, 1, RoundingMode.HALF_UP);

        if (total.compareTo(cap) > 0) {
            // 超限：进库休息规定年限（含触发当日起算的完整年限）
            LocalDate triggered = clock.today();
            int years = policy().restYearsAfterOverLimit();
            LocalDate eligible = triggered.plusYears(years);
            String reason = String.format("%d 年度累计受光 %s lx·h，超过行业分级年度上限 %s lx·h（%.1f%%）",
                    year, fmt(total), fmt(cap), ratioPercent);
            store.restRecords().put(item.id(),
                    new RestRecord(item.id(), triggered, years, eligible, reason));
            item.status(ArtifactStatus.REST_REQUIRED);
            addWarning(WarningLevel.CRITICAL, WarningKind.EXPOSURE_OVER_LIMIT,
                    item.id(), year, item.displayName() + " " + reason);
            addWarning(WarningLevel.CRITICAL, WarningKind.REST_REQUIRED,
                    item.id(), year, String.format(
                            "%s 已超限入库，按馆规须休息 %d 个完整年限，自 %s 起至 %s 届满后方可再展",
                            item.displayName(), years, triggered, eligible));
        } else if (total.compareTo(cap) == 0) {
            item.status(ArtifactStatus.IN_STORAGE);
            addWarning(WarningLevel.CRITICAL, WarningKind.EXPOSURE_OVER_LIMIT,
                    item.id(), year, String.format(
                            "%s %d 年度累计受光已达上限 %s lx·h，本年度不得再安排展出",
                            item.displayName(), year, fmt(cap)));
        } else if (total.compareTo(policy().warningThreshold(cap)) >= 0) {
            item.status(ArtifactStatus.IN_STORAGE);
            addWarning(WarningLevel.WARNING, WarningKind.EXPOSURE_NEAR_LIMIT,
                    item.id(), year, String.format(
                            "%s %d 年度累计受光 %s / %s lx·h（%.1f%%），已接近上限，请提前预警并控制后续展期",
                            item.displayName(), year, fmt(total), fmt(cap), ratioPercent));
        } else if (item.status() == ArtifactStatus.ON_EXHIBITION) {
            item.status(ArtifactStatus.IN_STORAGE);
        }
    }

    private void addWarning(WarningLevel level, WarningKind kind, String subjectId,
                             Integer year, String message) {
        store.warnings().add(new Warning(store.nextWarningId(), level, kind,
                subjectId, year, message, clock.today()));
    }

    private Exhibition requireExhibition(String id) {
        Exhibition ex = store.exhibitions().get(id);
        if (ex == null) {
            throw new NotFoundException("展览不存在: " + id);
        }
        return ex;
    }

    private List<ExposureSegment> toSegments(List<SegmentCommand> commands, ExposureSource defaultSource) {
        List<ExposureSegment> segments = new ArrayList<>();
        if (commands == null) {
            return segments;
        }
        for (SegmentCommand c : commands) {
            if (c == null) {
                continue;
            }
            if (c.subjectId() == null || c.subjectId().isBlank()) {
                throw new ValidationException("计量段缺少 subjectId");
            }
            if (c.date() == null) {
                throw new ValidationException("计量段 " + c.subjectId() + " 缺少日期");
            }
            if (c.lux() == null || c.openHours() == null) {
                throw new ValidationException("计量段 " + c.subjectId() + " 缺少照度或开放小时");
            }
            ExposureSource source = defaultSource;
            if (c.source() != null && !c.source().isBlank()) {
                try {
                    source = ExposureSource.valueOf(c.source().trim().toUpperCase());
                } catch (IllegalArgumentException ex) {
                    throw new ValidationException("未知受光数据来源: " + c.source());
                }
            }
            segments.add(new ExposureSegment(c.subjectId(), c.date(), c.lux(), c.openHours(), source));
        }
        return segments;
    }

    private Set<String> distinctSubjects(List<ExposureSegment> segments) {
        Set<String> ids = new LinkedHashSet<>();
        segments.forEach(s -> ids.add(s.subjectId()));
        return ids;
    }

    private static String requireText(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new ValidationException(field + " 不能为空");
        }
        return value.trim();
    }

    private static String fmt(BigDecimal value) {
        return value.stripTrailingZeros().toPlainString();
    }

    /** 台账分组键：对象 + 年度。 */
    private record SubjectYearKey(String subjectId, int year) {
    }
}
