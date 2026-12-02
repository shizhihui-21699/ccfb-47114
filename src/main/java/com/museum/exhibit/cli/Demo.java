package com.museum.exhibit.cli;

import com.museum.exhibit.calc.RotationPlanner;
import com.museum.exhibit.domain.ContractCheckResult;
import com.museum.exhibit.domain.LightSensitivityGrade;
import com.museum.exhibit.domain.PlanningRejectedException;
import com.museum.exhibit.domain.PolicyConfig;
import com.museum.exhibit.domain.RestRecord;
import com.museum.exhibit.domain.UsageStatus;
import com.museum.exhibit.domain.Warning;
import com.museum.exhibit.service.MuseumExhibitService;
import com.museum.exhibit.time.MutableClock;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 端到端业务演示：用一套贴近省博物馆藏品部日常的数据，串起题目全部难点——
 * 行业光照分级、lux×开放小时累加、本馆展与外馆借展统一记账、合同照度核对、
 * 80% 预警、超限休养 3 年及满期边界、册页各开分别计量。
 *
 * <p>运行：{@code ./build.sh demo}。末尾带关键数值自检，任一不符以退出码 1 失败。</p>
 */
public final class Demo {

    private final MutableClock clock = MutableClock.of(2026, 12, 3);
    private final MuseumExhibitService svc =
            new MuseumExhibitService(PolicyConfig.defaults(), clock);
    private final RotationPlanner rotation = new RotationPlanner();
    private final List<String> failures = new ArrayList<>();

    public static void main(String[] args) {
        Demo demo = new Demo();
        demo.run();
    }

    private void run() {
        printBanner("省博物馆 · 文物出展受光管理服务 —— 端到端演示");
        printLine("业务规则：受光量(lx·h)=展柜照度(lx)×观众开放小时(h)；本馆展与外馆借展统一按"
                + "计量对象+自然年度累加；纸本书画/织绣执行对光特别敏感分级。");
        printLine("策略：预警线 " + svc.policy().warningRatio() + "（80%），合同照度严格核对（容差 0%），"
                + "超限入库休息 " + svc.policy().restYearsAfterOverLimit() + " 个完整年限。");
        printStandards();

        registerCollection();
        scenarioPaperScroll();
        scenarioTextile();
        scenarioAlbum();
        scenarioBronze();
        printWarningDashboard();
        scenarioRestBoundary();

        System.out.println();
        if (failures.isEmpty()) {
            System.out.println("====================================================");
            System.out.println("演示自检全部通过 ✔  （共核对关键数值与规则边界）");
            System.out.println("可继续启动 HTTP 服务体验接口：./build.sh serve 8080");
            System.out.println("====================================================");
        } else {
            System.out.println("演示自检发现 " + failures.size() + " 处不符：");
            failures.forEach(f -> System.out.println("  ✗ " + f));
            System.exit(1);
        }
    }

    // ------------------------------------------------------------------

    private void printStandards() {
        section("一、光照限值按文物保护行业常见分级（GB/T 23863-2009 三档 + 年剂量参考）");
        System.out.printf("  %-12s %-8s %-18s %s%n", "分级", "照度上限", "年累计上限", "典型藏品");
        for (LightSensitivityGrade g : LightSensitivityGrade.values()) {
            String cap = g.annualLimitLuxHours() == null ? "不设硬上限"
                    : g.annualLimitLuxHours().stripTrailingZeros().toPlainString() + " lx·h";
            System.out.printf("  %-12s %-8s %-18s %s%n",
                    g.label(), g.maxCaseIlluminanceLux() + " lx", cap,
                    g.typicalCategories().length() > 34
                            ? g.typicalCategories().substring(0, 34) + "…" : g.typicalCategories());
        }
        System.out.println("  注：纸本书画/织绣年剂量 120000 lx·h ≈ 50lx × 8h/日 × 300 开放日；限值可按馆规配置。");
    }

    private void registerCollection() {
        section("二、登记藏品（含一套六开册页）");
        svc.registerArtifact(new MuseumExhibitService.RegisterArtifactCommand(
                "ART-001", "纸本设色《秋山行旅图》轴", "纸本书画", null));
        svc.registerArtifact(new MuseumExhibitService.RegisterArtifactCommand(
                "ART-002", "石青地绣云龙纹袍", "织绣刺绣", null));
        svc.registerArtifact(new MuseumExhibitService.RegisterArtifactCommand(
                "ART-003", "西周青铜鼎", "青铜器", null));

        List<MuseumExhibitService.LeafCommand> leaves = new ArrayList<>();
        String[] leafNames = {"牡丹", "荷花", "菊花", "梅花", "兰花", "竹石"};
        for (int i = 0; i < 6; i++) {
            leaves.add(new MuseumExhibitService.LeafCommand(
                    String.format("PAGE-%02d", i + 1), "《花卉册》第" + (i + 1) + "开·" + leafNames[i]));
        }
        svc.registerAlbum(new MuseumExhibitService.RegisterAlbumCommand(
                "ALBUM-001", "《花卉册》", "纸本设色册页", leaves));

        printLine("已登记：ART-001 纸本立轴（" + svc.subject("ART-001").grade().label()
                + "，上限 " + fmt(svc.subject("ART-001").grade().annualLimitLuxHours()) + " lx·h/年）");
        printLine("已登记：ART-002 织绣袍（同级）；ART-003 青铜鼎（对光不敏感，300 lx 档）");
        printLine("已登记：ALBUM-001《花卉册》6 开 → PAGE-01..PAGE-06，各开独立计量。");
        check("册页 6 开全部登记为独立计量对象", svc.album("ALBUM-001").leafCount() == 6);
    }

    private void scenarioPaperScroll() {
        section("三、纸本立轴 ART-001：本馆两场 + 外馆借展，累计超限触发休养");

        // 本馆第一场：45 lx × 240 开放小时
        svc.recordCompletedExhibition(show("EXH-2026-01", "笔墨华章·纸本书画特展", "本馆陈列厅", "LOCAL",
                seg("ART-001", "2026-03-15", "45", "240", "RECORDED")));
        // 本馆第二场：50 lx × 600h
        svc.recordCompletedExhibition(show("EXH-2026-02", "宋元书画名作展", "本馆陈列厅", "LOCAL",
                seg("ART-001", "2026-06-20", "50", "600", "RECORDED")));
        UsageStatus mid = svc.usage("ART-001", 2026);
        printLine("本馆两场后累计：" + fmt(mid.accumulatedLuxHours()) + " lx·h"
                + "（10800 + 30000），用量 " + pct(mid) + "。");
        check("本馆两场累计 40800", mid.accumulatedLuxHours().compareTo(new BigDecimal("40800")) == 0);

        // 借展合同：约定 ≤50 lx
        svc.registerContract(new MuseumExhibitService.ContractCommand(
                "C-LOAN-001", "EXH-LOAN-001", "邻省博物馆",
                new BigDecimal("50"), BigDecimal.ZERO,
                LocalDate.of(2026, 9, 1), LocalDate.of(2026, 11, 30), List.of("ART-001")));

        // 排期预演：按合同值 50lx × 计划 1500h
        var loanCmd = show("EXH-LOAN-001", "古代书画交流展（借展）", "邻省博物馆", "LOAN_EXTERNAL",
                seg("ART-001", "2026-11-30", "50", "1500", "PLANNED"));
        var plan = svc.planExhibition(loanCmd);
        printLine("借展排期预演：计划剂量 75000，预测全年 "
                + fmt(plan.lines().get(0).projected()) + " lx·h（"
                + plan.lines().get(0).usageRatio().multiply(BigDecimal.valueOf(100))
                        .setScale(1, java.math.RoundingMode.HALF_UP) + "%）");
        plan.warnings().forEach(w -> printLine("  [排期预警] " + w));
        check("借展计划在额度内但触发临近预警", plan.feasible() && !plan.warnings().isEmpty());

        svc.scheduleExhibition(loanCmd);
        svc.startExhibition("EXH-LOAN-001");

        // 外馆报送实测照度：46/49/52/57
        ContractCheckResult check = svc.submitIlluminanceReport(
                new MuseumExhibitService.ReportCommand("RPT-001", "C-LOAN-001",
                        LocalDate.of(2026, 12, 1), List.of(
                        new BigDecimal("46"), new BigDecimal("49"),
                        new BigDecimal("52"), new BigDecimal("57"))));
        printLine("外馆照度核对：报送读数 " + check.readings().size() + " 条，合同约定 50 lx（容差 0）");
        printLine("  核对结论：" + (check.withinContract() ? "合格" : "不合格——发现越限读数 "
                + check.violations().size() + " 条；最大 " + fmt(check.maxReportedLux())
                + " lx，较合同偏差 " + check.maxDeviationPercent() + "%；均值 "
                + fmt(check.averageReportedLux()) + " lx"));
        check("合同核对判定不合格且识别 52/57 两条越限",
                !check.withinContract() && check.violations().size() == 2);

        // 按外馆实际均值照度 × 实际开放 1600h 结算
        svc.completeExhibition("EXH-LOAN-001", List.of(
                seg("ART-001", "2026-11-30", check.averageReportedLux().toPlainString(), "1600", "EXTERNAL_REPORT")));

        UsageStatus over = svc.usage("ART-001", 2026);
        RestRecord rest = svc.restRecord("ART-001");
        printLine("借展结算（实际 51 lx × 1600h = 81600）后全年累计："
                + fmt(over.accumulatedLuxHours()) + " / " + fmt(over.annualLimitLuxHours())
                + " lx·h（" + pct(over) + "）→ " + (over.overLimit() ? "【超限】" : "未超限"));
        printLine("处置：文物状态=" + svc.subject("ART-001").status().label()
                + "；入库休养 " + rest.requiredYears() + " 年，" + rest.triggeredDate()
                + " 起至 " + rest.eligibleDate() + " 届满方可再展。");
        check("ART-001 累计 122400 超限", over.overLimit()
                && over.accumulatedLuxHours().compareTo(new BigDecimal("122400")) == 0);
        check("ART-001 休养到期日 2029-12-03",
                rest.eligibleDate().equals(LocalDate.of(2029, 12, 3)));
    }

    private void scenarioTextile() {
        section("四、织绣 ART-002：本馆展 + 合规借展，累计到 81.25% 触发提前预警");

        svc.recordCompletedExhibition(show("EXH-2026-03", "锦绣华章·织绣艺术展", "本馆织绣厅", "LOCAL",
                seg("ART-002", "2026-04-18", "50", "1000", "RECORDED"))); // 50000

        svc.registerContract(new MuseumExhibitService.ContractCommand(
                "C-LOAN-002", "EXH-LOAN-002", "江南丝绸博物馆",
                new BigDecimal("50"), BigDecimal.ZERO,
                LocalDate.of(2026, 5, 1), LocalDate.of(2026, 6, 30), List.of("ART-002")));
        svc.scheduleExhibition(new MuseumExhibitService.ScheduleExhibitionCommand(
                "EXH-LOAN-002", "织绣精品借展", "江南丝绸博物馆", "LOAN_EXTERNAL",
                LocalDate.of(2026, 5, 1), LocalDate.of(2026, 6, 30), "C-LOAN-002",
                List.of(seg("ART-002", "2026-06-30", "50", "1000", "PLANNED"))));
        svc.startExhibition("EXH-LOAN-002");
        ContractCheckResult ok = svc.submitIlluminanceReport(
                new MuseumExhibitService.ReportCommand("RPT-002", "C-LOAN-002",
                        LocalDate.of(2026, 7, 1), List.of(
                        new BigDecimal("44"), new BigDecimal("47"),
                        new BigDecimal("49"), new BigDecimal("50"))));
        svc.settleLoanWithReport("EXH-LOAN-002", "RPT-002"); // 均值 47.5 × 1000 = 47500

        UsageStatus u = svc.usage("ART-002", 2026);
        printLine("合同核对：" + (ok.withinContract() ? "全部读数 ≤ 50 lx，合格（均值 "
                + fmt(ok.averageReportedLux()) + " lx）" : "不合格"));
        printLine("ART-002 全年累计：" + fmt(u.accumulatedLuxHours()) + " / "
                + fmt(u.annualLimitLuxHours()) + " lx·h（" + pct(u) + "）→ "
                + u.level().label() + "级状态，提前预警已生成。");
        check("ART-002 累计 97500 且进入预警",
                u.accumulatedLuxHours().compareTo(new BigDecimal("97500")) == 0 && u.nearLimit());
    }

    private void scenarioAlbum() {
        section("五、《花卉册》六开轮流翻页：各页分别计量、分别预警/休养");

        List<String> ids = new ArrayList<>();
        for (int i = 1; i <= 6; i++) {
            ids.add(String.format("PAGE-%02d", i));
        }

        // 第一场：300 开放小时六开均分（每页 50h）
        Map<String, BigDecimal> eq = rotation.equalAllocation(new BigDecimal("300"), ids);
        List<MuseumExhibitService.SegmentCommand> s1 = new ArrayList<>();
        for (String id : ids) {
            s1.add(seg(id, "2026-05-10", "50", eq.get(id).toPlainString(), "RECORDED"));
        }
        svc.recordCompletedExhibition(show("EXH-ALB-001", "《花卉册》轮流翻页展（一）",
                "本馆书画厅", "LOCAL", s1));

        // 第二场：各页实际翻页时长不同
        String[] hours2 = {"200", "180", "160", "140", "120", "100"};
        List<MuseumExhibitService.SegmentCommand> s2 = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            s2.add(seg(ids.get(i), "2026-09-10", "50", hours2[i], "RECORDED"));
        }
        svc.recordCompletedExhibition(show("EXH-ALB-002", "《花卉册》轮流翻页展（二）",
                "本馆书画厅", "LOCAL", s2));

        // 第三场：第一开作为重点开页长时间展出
        String[] hours3 = {"1800", "300", "240", "200", "160", "120"};
        List<MuseumExhibitService.SegmentCommand> s3 = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            s3.add(seg(ids.get(i), "2026-11-10", "50", hours3[i], "RECORDED"));
        }
        svc.recordCompletedExhibition(show("EXH-ALB-003", "《花卉册》重点开页轮展",
                "本馆书画厅", "LOCAL", s3));

        printLine("前三场后各开年度累计（lx·h）与用量：");
        System.out.println("  开页     累计受光     占上限     状态");
        for (String id : ids) {
            UsageStatus u = svc.usage(id, 2026);
            System.out.printf("  %-8s %-12s %-9s %s%n", id,
                    fmt(u.accumulatedLuxHours()), pct(u), u.level().label());
        }
        UsageStatus p1Mid = svc.usage("PAGE-01", 2026);
        check("PAGE-01 三场后 102500 触发预警",
                p1Mid.accumulatedLuxHours().compareTo(new BigDecimal("102500")) == 0 && p1Mid.nearLimit());
        check("PAGE-06 仅 13500，与首页独立",
                svc.accumulated("PAGE-06", 2026).compareTo(new BigDecimal("13500")) == 0);

        // 第四场：PAGE-01 计划 300h（预演可行），实际翻页 400h → 超限
        var cmd4 = show("EXH-ALB-004", "第一开专题展", "本馆书画厅", "LOCAL",
                seg("PAGE-01", "2026-12-01", "50", "300", "PLANNED"));
        check("PAGE-01 第四场计划预演可行（计划 15000 后 117500）", svc.planExhibition(cmd4).feasible());
        svc.scheduleExhibition(cmd4);
        svc.startExhibition("EXH-ALB-004");
        svc.completeExhibition("EXH-ALB-004",
                List.of(seg("PAGE-01", "2026-12-01", "50", "400", "RECORDED")));

        UsageStatus p1 = svc.usage("PAGE-01", 2026);
        RestRecord p1Rest = svc.restRecord("PAGE-01");
        printLine("第四场实际结算后 PAGE-01：" + fmt(p1.accumulatedLuxHours())
                + " lx·h（" + pct(p1) + "）→ 超限，该开单独休养至 " + p1Rest.eligibleDate()
                + "；其余五开不受影响（PAGE-02 累计 " + fmt(svc.accumulated("PAGE-02", 2026)) + "）。");
        check("PAGE-01 最终 122500 超限并休养至 2029-12-03",
                p1.overLimit() && p1Rest.eligibleDate().equals(LocalDate.of(2029, 12, 3)));
        check("PAGE-02 无休养记录", svc.restRecord("PAGE-02") == null);

        // 整套册页 2027 再展（含 PAGE-01）→ 阻断
        List<MuseumExhibitService.SegmentCommand> nextYear = new ArrayList<>();
        for (String id : ids) {
            nextYear.add(seg(id, "2027-03-01", "50", "20", "PLANNED"));
        }
        try {
            svc.scheduleExhibition(show("EXH-ALB-2027", "《花卉册》2027 轮展",
                    "本馆书画厅", "LOCAL", nextYear));
            check("含超限页的整套册页展应被阻断", false);
        } catch (PlanningRejectedException e) {
            printLine("整套册页 2027 排展被阻断：");
            e.blockers().forEach(b -> printLine("  ✗ " + b));
            check("阻断原因指向 PAGE-01/第一开休养",
                    e.blockers().stream().anyMatch(b -> b.contains("第1开") || b.contains("PAGE-01")));
        }

        // 只展未超限的 PAGE-02 → 允许
        svc.scheduleExhibition(show("EXH-PAGE2-2027", "第二开单独展", "本馆书画厅", "LOCAL",
                List.of(seg("PAGE-02", "2027-03-01", "50", "20", "PLANNED"))));
        printLine("仅安排未超限的 PAGE-02 单独展出：排期成功。");
        check("PAGE-02 单独 2027 展可排期", svc.exhibition("EXH-PAGE2-2027").status()
                == com.museum.exhibit.domain.ExhibitionStatus.PLANNED);
    }

    private void scenarioBronze() {
        section("六、对照：对光不敏感的青铜鼎执行 300 lx 档，不设年度剂量硬上限");
        svc.recordCompletedExhibition(show("EXH-2026-04", "吉金耀采·青铜器展", "本馆青铜厅", "LOCAL",
                seg("ART-003", "2026-06-01", "300", "2000", "RECORDED"))); // 600000
        UsageStatus u = svc.usage("ART-003", 2026);
        printLine("ART-003 受光 " + fmt(u.accumulatedLuxHours()) + " lx·h（300lx×2000h）；"
                + "分级=" + u.grade().label() + "，年度硬上限=" + (u.capEnforced() ? "有" : "无")
                + "，不产生预警/休养。");
        check("青铜器无年度上限且无休养", !u.capEnforced() && svc.restRecord("ART-003") == null);
    }

    private void printWarningDashboard() {
        section("七、预警/告警事件流（截至演示时钟 " + clock.today() + "）");
        List<Warning> ws = svc.warnings();
        long critical = ws.stream().filter(w -> w.level().name().equals("CRITICAL")).count();
        long warning = ws.stream().filter(w -> w.level().name().equals("WARNING")).count();
        printLine("共 " + ws.size() + " 条：严重 " + critical + " 条，预警 " + warning + " 条（另有排期预测提示）。");
        for (Warning w : ws) {
            System.out.printf("  [%-8s][%-38s] %s%n", w.level().label(), w.kind().name(), w.message());
        }
        check("存在合同照度不符严重告警",
                ws.stream().anyMatch(w -> w.kind() == com.museum.exhibit.domain.WarningKind.CONTRACT_ILLUMINANCE_MISMATCH));
        check("存在 ART-002 接近上限预警",
                ws.stream().anyMatch(w -> w.kind() == com.museum.exhibit.domain.WarningKind.EXPOSURE_NEAR_LIMIT
                        && "ART-002".equals(w.subjectId())));
    }

    private void scenarioRestBoundary() {
        section("八、休养年限边界：提前一天仍禁展，满 3 年当日恢复");
        printLine("ART-001 休养到期日 2029-12-03。把时钟拨到 2029-12-02 …");
        clock.set(LocalDate.of(2029, 12, 2));
        check("到期前一天仍在休养期", svc.isInRest("ART-001"));
        try {
            svc.scheduleExhibition(show("EXH-2030-TRY", "2030 书画展（试探）", "本馆", "LOCAL",
                    List.of(seg("ART-001", "2030-03-01", "50", "100", "PLANNED"))));
            check("到期前一天排展应被拒绝", false);
        } catch (PlanningRejectedException e) {
            printLine("  2029-12-02 排展被拒绝：" + e.blockers().get(0));
        }

        printLine("把时钟拨到 2029-12-03（满 3 个完整年限当日）…");
        clock.set(LocalDate.of(2029, 12, 3));
        check("满期当日休养解除", !svc.isInRest("ART-001"));
        var ex = svc.scheduleExhibition(show("EXH-2030-OK", "2030 书画展（恢复展出）", "本馆", "LOCAL",
                List.of(seg("ART-001", "2030-03-01", "50", "100", "PLANNED"))));
        printLine("  2029-12-03 排展成功：展览 " + ex.id() + " 状态=" + ex.status().label()
                + "；2030 年度额度重新计算。");
        check("满期当日可成功排展", ex.status() == com.museum.exhibit.domain.ExhibitionStatus.PLANNED);
    }

    // ------------------------------------------------------------------
    // 小工具
    // ------------------------------------------------------------------

    private static MuseumExhibitService.SegmentCommand seg(String subjectId, String date,
                                                           String lux, String hours, String source) {
        return new MuseumExhibitService.SegmentCommand(subjectId, LocalDate.parse(date),
                new BigDecimal(lux), new BigDecimal(hours), source);
    }

    private static MuseumExhibitService.ScheduleExhibitionCommand show(
            String id, String title, String venue, String venueType,
            List<MuseumExhibitService.SegmentCommand> segments) {
        return new MuseumExhibitService.ScheduleExhibitionCommand(
                id, title, venue, venueType,
                LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31), null, segments);
    }

    /** 单段/多段便捷重载（可变参数）。 */
    private static MuseumExhibitService.ScheduleExhibitionCommand show(
            String id, String title, String venue, String venueType,
            MuseumExhibitService.SegmentCommand... segments) {
        return show(id, title, venue, venueType, List.of(segments));
    }

    private static String fmt(BigDecimal v) {
        return v == null ? "-" : v.stripTrailingZeros().toPlainString();
    }

    private static String pct(UsageStatus u) {
        if (u.usageRatio() == null) {
            return "无上限";
        }
        return u.usageRatio().multiply(BigDecimal.valueOf(100))
                .setScale(1, java.math.RoundingMode.HALF_UP).toPlainString() + "%";
    }

    private void check(String label, boolean condition) {
        if (!condition) {
            failures.add(label);
            System.out.println("  [自检失败] " + label);
        }
    }

    private static void section(String title) {
        System.out.println();
        System.out.println("------------------------------------------------------------");
        System.out.println(title);
        System.out.println("------------------------------------------------------------");
    }

    private static void printBanner(String text) {
        System.out.println("============================================================");
        System.out.println(text);
        System.out.println("============================================================");
    }

    private static void printLine(String text) {
        System.out.println(text);
    }
}
