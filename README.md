# 省博物馆 · 文物出展受光管理服务（Java）

面向省博物馆藏品部的**文物出展 / 借展光照管理后端服务**。核心解决纸本书画、织绣等
光敏感文物在多次展出（含借给外馆）中的**累计受光量计量、年度上限控制、超限入库休养、
册页逐开计量、外馆照度合同核对与临限预警**。

- 纯 Java 17 编写，**零第三方依赖**：领域逻辑、自测框架、HTTP 服务全部只用 JDK API。
- 一条命令完成编译 + 52 个测试：`./build.sh test`（只需 JDK 17+，已在 JDK 21 验证）。
- 自带端到端业务演示：`./build.sh demo`；自带 REST 服务：`./build.sh serve 8080`。

---

## 1. 需求点与实现对照

| 题目要求 | 实现方式 | 主要代码 | 覆盖测试 |
|---|---|---|---|
| Java 文物出展管理服务 | 分层领域服务 + 内存仓储 + JDK 内置 HTTP REST 服务（可替换为数据库/Spring） | `service/MuseumExhibitService.java`、`web/ExhibitHttpServer.java` | `HttpApiTest`、`LifecycleServiceTest` |
| 纸本书画、织绣对光敏感，按行业常见分级设光照限值 | 三档分级枚举，依据 GB/T 23863-2009《博物馆照明设计规范》：特别敏感 ≤50 lx、敏感 ≤150 lx、不敏感 ≤300 lx；年累计剂量参考 120 000 / 600 000 lx·h（不敏感档不设硬上限）；类别关键词自动判级，可显式覆盖 | `domain/LightSensitivityGrade.java`、`domain/CategoryRegistry.java`、`domain/PolicyConfig.java` | `StandardCatalogTest` |
| 每次展出按**展柜照度 × 开放小时**累加曝光量 | `ExposureSegment(lux, openHours)`，剂量 = `lux × openHours`（BigDecimal 精确计算）；一场展览多段求和；开放小时只计观众开放时间 | `domain/ExposureSegment.java`、`calc/ExposureCalculator.java` | `CalculatorTest` |
| 每件**每年**累计受光量有上限 | 台账按 `计量对象 + 自然年度` 分账；跨年度展期按每段日期归年；本馆展与借展写入同一台账 | `domain/ExposureAccount.java`、`MuseumExhibitService` 过账逻辑 | `LedgerQuotaTest`（含跨年、对象隔离） |
| 借给外馆的展期也要算进去 | 借展是 `VenueType.LOAN_EXTERNAL` 的展览，结算同样过账；支持以外馆报送实测照度结算 | `domain/VenueType.java`、`completeExhibition(...)`、`settleLoanWithReport(...)` | `LoanReconciliationTest.loanDoseUsesReportedActuals...` |
| 超限文物进库休息**够规定年限**才能再展 | 过账后若 `累计 > 年度上限`（严格超限；恰好等于为达限告警），生成 `RestRecord`：到期日 = 触发日 + 可配置休养年数（默认 3 年，书画/织绣行业常见 2~3 年）；排展/开始前强制校验，**满期当日即放行**，前一天仍阻断；时钟可注入以便确定性验证边界 | `domain/RestRecord.java`、`time/MutableClock.java`、`evaluatePlan(...)`、`evaluateAfterPosting(...)` | `RestPolicyTest`（到期前一天/满期当日/年限可配）、`LedgerQuotaTest` |
| 同一套册页轮流翻页，**各页分别计量** | `Album` 为著录单位，每一开是独立 `AlbumLeaf`（`LightItem`），有独立年度台账、预警与休养记录；`RotationPlanner` 把总开放小时按均分/权重分到各开并生成各自计量段；整套册页排展时逐页校验，任一页休养则整展阻断，单页可单独展 | `domain/Album.java`、`domain/AlbumLeaf.java`、`calc/RotationPlanner.java` | `AlbumTest`（均分、差异化时长、单页超限独立休养并阻断整套、借展逐页） |
| 外馆报来的展柜照度要和**借展合同约定**核对 | `LoanContract(agreedLux, tolerancePercent)` + `ExternalIlluminanceReport(多条读数)`；`LoanReconciler` 逐条与 `约定值×(1+容差)` 比较，产出逐条结果、越限明细、最大偏差百分比；不合格产生 CRITICAL 预警并留痕；剂量可按报送均值结算 | `service/LoanReconciler.java`、`domain/ContractCheckResult.java`、`web` 合同/报告接口 | `LoanReconciliationTest`（合格、越限、容差边界、合同不匹配、服务留痕与告警） |
| 快到上限**提前预警** | 预警比例可配（默认 0.80）：达到 80% 生成 `EXPOSURE_NEAR_LIMIT` 预警；排展预演预测达到 80% 给出提示事件；达到上限 CRITICAL；超限生成 `EXPOSURE_OVER_LIMIT` + `REST_REQUIRED`；合同不符生成 `CONTRACT_ILLUMINANCE_MISMATCH`；`GET /api/warnings` 查询 | `domain/Warning*.java`、`UsageStatus.java`、`WarningService` 逻辑在门面内 | `LedgerQuotaTest`（80% 边界/阈值下不告警/达限/超限）、各场景测试、`HttpApiTest` |
| 排展前置校验（服务化） | 排期预演合并「已结算 + 其他已排期/展出中承诺 + 本次计划」，对休养中对象与预测超上限给出全部阻断原因，抛 `PlanningRejectedException`（HTTP 409）；预演不落库 | `PlanResult`、`SubjectPlanLine`、`planExhibition/scheduleExhibition` | `RestPolicyTest.committedPlannedShowsCountTowardProjection` 等 |

---

## 2. 行业限值与计算口径（可配置）

默认策略 `PolicyConfig.defaults()`：

| 分级 | 典型藏品 | 展柜照度上限 | 年累计受光上限 |
|---|---|---:|---:|
| 对光特别敏感 `PAPER_TEXTILE` | 纸本书画、卷轴、册页各开、手稿文献、水彩素描、拓片、邮票照片、皮毛、**织绣刺绣** | **50 lx** | **120 000 lx·h** |
| 对光敏感 `LIGHT_SENSITIVE` | 油画/丙烯、漆器、染色皮革、骨角器、竹木器 | 150 lx | 600 000 lx·h |
| 对光不敏感 `LIGHT_INSENSITIVE` | 陶瓷、青铜器、金银器、玉石、玻璃、石材 | 300 lx | 不设年度硬上限（只控照度） |

口径说明：

- 照度三档取自 **GB/T 23863-2009《博物馆照明设计规范》** 对展品面照度的分级；年累计剂量采用文物预防性保护行业常用参考值——特别敏感类按 `50 lx × 8 h/日 × 300 开放日 ≈ 120 000 lx·h/年` 控制。
- 「超限休息年限」属于馆内展陈管理规定而非照明标准，默认 **3 个完整年限**（书画/织绣行业常见 2~3 年做法），通过 `PolicyConfig` 构造参数或在装配处替换即可调整；预警比例默认 `0.80`、合同核对容差默认 `0%`（严格核对，读数等于允许上限视为合格）。
- 所有数值运算使用 `BigDecimal`（平均值保留 4 位、比例 4 位、百分比 1~2 位，`HALF_UP`），边界比较用 `compareTo`，避免浮点误差导致的限额边界争议。
- 类别判级在无法识别时**保守降级为「对光特别敏感」**，也可用命令中的 `grade` 字段显式指定。

> 若馆方有自己的限值表/休息年限，只需替换 `LightSensitivityGrade` 常量或注入自定义 `PolicyConfig`，领域规则与测试无需改动。

---

## 3. 快速开始

要求：**JDK 17 或更高**（开发机已装 Homebrew `openjdk@21` / `openjdk@17`，脚本会自动探测 `JAVA_HOME` 与常见安装路径）。无需 Maven/Gradle、无需联网、无第三方依赖。

```bash
# 编译 + 运行全部 52 个测试（零依赖自研测试运行器，失败时退出码 1）
./build.sh test

# 运行端到端业务演示（八幕场景 + 关键数值自检，约 2 秒）
./build.sh demo

# 启动 REST 服务（默认 8080，可传端口）
./build.sh serve 8080

# 只编译 / 清理
./build.sh compile
./build.sh clean
```

也支持 Gradle（本机 Gradle 9.9.2 验证通过）：

```bash
gradle runTests     # 编译并运行同一套测试
gradle runDemo      # 运行演示
gradle runServer -Pport=8080
```

> 说明：项目未使用 JUnit，测试是随仓库提供的零依赖注解/断言/运行器（`src/test/java/.../test/`），
> 因此 `javac` + `java` 即可在干净环境复现；`pom.xml` 已配置 `exec-maven-plugin` 在 `mvn test` 阶段运行同一测试器。

### 演示覆盖的故事线（`./build.sh demo` 输出摘要）

1. 登记纸本立轴 ART-001、织绣袍 ART-002、青铜鼎 ART-003 与六开《花卉册》PAGE-01..06；
2. ART-001 本馆两场累计 40 800 lx·h；外馆借展合同约定 50 lx，排期预演预测 115 800（96.5%）预警；
   外馆报送 `[46,49,52,57]` → 核对不合格（52/57 越限，最大偏差 14%，均值 51）；按实际 `51×1600=81 600`
   结算后全年 **122 400 > 120 000** → 强制休养至 **2029-12-03**；
3. ART-002 本馆 50 000 + 合规借展（报送均值 47.5，`47.5×1000=47 500`）= **97 500（81.3%）** → 提前预警；
4. 册页三场轮转，PAGE-01 累计 102 500（85.4% 预警）；第四场计划 300h、实际 400h 后 **122 500 超限**，
   仅 PAGE-01 独立休养；整套册页 2027 再展被阻断，PAGE-02 单独展成功；
5. 青铜鼎 `300×2000=600 000` 但不设年度硬上限，不预警；
6. 时钟拨到 **2029-12-02 仍拒展**，拨到 **2029-12-03（满 3 年当日）放行**。

---

## 4. HTTP API（JSON）

启动 `./build.sh serve 8080` 后：

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/health` | 健康检查（含服务端日期） |
| GET | `/api/policy` | 当前策略与三档光照限值表 |
| POST | `/api/catalog/artifacts` | 登记单件文物 `{id,name,category,grade?}` |
| POST | `/api/catalog/albums` | 登记册页及各开 `{id,name,category,leaves:[{id,name}]}` |
| GET | `/api/catalog/subjects/{id}` | 查计量对象（文物或册页页）+ 分级 + 状态 |
| GET | `/api/catalog/albums/{id}` | 查册页及其各开 |
| GET | `/api/accounts?year=2026` | 全部对象年度用量 |
| GET | `/api/accounts/{subjectId}?year=2026` | 单对象年度用量/比例/预警级别 |
| GET | `/api/rest/{subjectId}` | 休养记录与是否在休养期 |
| POST | `/api/exhibitions/plan` | 排展预演（不落库），返回逐对象预测与阻断/预警 |
| POST | `/api/exhibitions` | 排期（校验失败返回 **409** + `blockers`） |
| GET | `/api/exhibitions` / `/api/exhibitions/{id}` | 展览列表/详情（含计量段） |
| POST | `/api/exhibitions/{id}/start` | 开始展出 |
| POST | `/api/exhibitions/{id}/complete` | 结算（body 可带 `{"segments":[...]}` 实际计量段） |
| POST | `/api/exhibitions/{id}/settle-loan` | `{"reportId":"..."}` 用外馆报告均值照度结算借展 |
| POST | `/api/exhibitions/{id}/cancel` | 取消 |
| POST | `/api/loans/contracts` | 登记借展合同 `{id,externalVenue,agreedLux,tolerancePercent,startDate,endDate,subjectIds}` |
| POST | `/api/loans/reports` | 报送外馆照度 `{id?,contractId,reportedAt,readings:[...]}`，返回核对结果 |
| GET | `/api/loans/contracts/{id}` | 合同 + 最近一次核对结果 |
| GET | `/api/warnings?year=2026` | 预警事件流 |
| POST | `/api/exposure/historical` | 补录历史/旧系统受光 `{subjectId,date,lux,openHours,reference?}` |

### curl 示例

```bash
# 登记一件纸本书画
curl -s -X POST http://127.0.0.1:8080/api/catalog/artifacts \
  -H 'Content-Type: application/json' \
  --data '{"id":"ART-1","name":"纸本《春江图》轴","category":"纸本书画"}'

# 登记借展合同（约定 50 lx）
curl -s -X POST http://127.0.0.1:8080/api/loans/contracts \
  -H 'Content-Type: application/json' \
  --data '{"id":"C-1","externalVenue":"某外馆","agreedLux":50,"tolerancePercent":0,"subjectIds":["ART-1"]}'

# 外馆报送照度并核对（[48,51,56] 中 51/56 越限）
curl -s -X POST http://127.0.0.1:8080/api/loans/reports \
  -H 'Content-Type: application/json' \
  --data '{"id":"R-1","contractId":"C-1","readings":[48,51,56]}'

# 排展（预计超年度上限时返回 409 与全部阻断原因）
curl -s -i -X POST http://127.0.0.1:8080/api/exhibitions \
  -H 'Content-Type: application/json' \
  --data '{"id":"EXH-1","title":"特展","venueName":"本馆","venueType":"LOCAL",
           "segments":[{"subjectId":"ART-1","date":"2026-03-01","lux":45,"openHours":240}]}'

curl -s "http://127.0.0.1:8080/api/warnings?year=2026"
```

错误码约定：`400` 参数/JSON 非法；`404` 对象不存在；`409` 业务规则阻断（休养期、预测超上限、状态非法）。

---

## 5. 领域模型与关键规则

```
LightItem (abstract)                受光计量主体：id/name/grade/status
├── Artifact                         单件文物（书画、织绣、青铜器…）
└── AlbumLeaf                        册页的一“开”（独立台账/预警/休养）
Album                                册页著录单位，持有 List<AlbumLeaf>

LightSensitivityGrade                行业分级：50/150/300 lx + 年剂量参考
PolicyConfig                         预警比例 0.80 / 合同容差 0% / 休养 3 年 / 超量硬阻断

Exhibition (状态机 PLANNED→ONGOING→COMPLETED / CANCELLED)
├── VenueType LOCAL | LOAN_EXTERNAL  本馆展 / 外馆借展（都计账）
└── List<ExposureSegment>             subjectId + date(归年) + lux + openHours + source
        剂量 doseLuxHours = lux × openHours (BigDecimal)

LoanContract                         合同约定照度 + 容差 + 关联对象/展期
ExternalIlluminanceReport            外馆多条读数（max/min/avg）
ContractCheckResult / ReadingCheck   逐条核对 + 越限明细 + 偏差%

ExposureAccount (subjectId, year)    年度台账：累计值 + PostedExposure 明细
RestRecord                           超限休养：触发日 + 年限 + eligibleDate（含当日可展）
Warning (level/kind/subjectId/year)  预警事件流
PlanResult / SubjectPlanLine         排展预演：已结算+其他承诺+本次 → 预测，阻断/提示
```

核心规则顺序（`MuseumExhibitService` 所有写操作 `synchronized`，可直接支撑多线程 HTTP）：

1. **登记**：类别关键词判级（可显式覆盖）；册页按开建立独立计量主体。
2. **排展预演/排期**：
   - 逐对象检查 `RestRecord`：`today < eligibleDate` → 阻断（满期当日放行，并惰性恢复状态）；
   - 按 `对象+年度` 汇总 `已结算台账 + 其他 PLANNED/ONGOING 展览承诺 + 本次计划`；
   - 有年度上限且预测 `> cap` → 硬阻断（可配）；预测 `≥ cap×warningRatio` → 预警提示但可排期。
3. **开始**：按当前时钟/台账重新校验一次，通过后对象置 `ON_EXHIBITION`。
4. **结算过账**：各段写入对应年度台账；随后逐对象逐年度评估：
   - `累计 > cap` → 生成/更新 `RestRecord`（到期日 = 结算日 + 休养年数），对象置 `REST_REQUIRED`，
     发 `EXPOSURE_OVER_LIMIT` 与 `REST_REQUIRED` 严重告警；
   - `累计 == cap` → CRITICAL 达限告警，本年度不得再排（后续任何正剂量预测都会被阻断）；
   - `cap×0.8 ≤ 累计 < cap` → `EXPOSURE_NEAR_LIMIT` 预警；
   - 不设上限的分级只记账、不预警不休养。
5. **借展核对**：报告逐条读数与合同允许上限比较；不合格发 `CONTRACT_ILLUMINANCE_MISMATCH`
   严重告警；结算时可用报告平均照度替换计划照度（实际受光口径）。
6. **时钟抽象**：领域逻辑依赖 `TimeProvider` 而非 `LocalDate.now()`，测试用 `MutableClock`
   精确验证休养边界；HTTP 生产环境用系统时钟。

持久化目前是线程安全的内存仓储 `MuseumStore`（随服务生命周期）。生产落地时只需把
`MuseumStore` 的 Map 替换为数据库仓储（表建议：`artifact`、`album_leaf`、`exhibition`、
`exposure_segment`、`exposure_account`、`loan_contract`、`illuminance_report`、
`contract_check`、`rest_record`、`warning`），领域服务与规则无需改动；HTTP 层也可平滑换成
Spring Boot（领域类不依赖任何框架）。

---

## 6. 项目结构

```
src/main/java/com/museum/exhibit/
├── domain/        领域模型、行业分级、策略、异常与值对象（30 个类型）
├── time/          TimeProvider 时钟抽象 + MutableClock（测试确定性边界）
├── calc/          ExposureCalculator（lux×小时）、RotationPlanner（册页轮转分配）
├── store/         MuseumStore 内存仓储（可替换为数据库实现）
├── service/       MuseumExhibitService（门面/编排）、LoanReconciler（合同照度核对）
├── web/           Json（零依赖 JSON 解析/序列化）、Views、ExhibitHttpServer（JDK HttpServer）
└── cli/           Demo（八幕端到端演示 + 关键数值自检）
src/test/java/com/museum/exhibit/test/
├── Test.java / Assertions.java / TestRunner.java / TestSupport.java   零依赖测试框架
└── CalculatorTest / StandardCatalogTest / LedgerQuotaTest / RestPolicyTest
    LoanReconciliationTest / AlbumTest / LifecycleServiceTest / HttpApiTest（共 52 个用例）
build.sh           探测 JDK、编译、测试、演示、启动服务（主入口，已 chmod +x）
build.gradle / settings.gradle / pom.xml   可选构建方式（gradle runTests / mvn test）
```
```

## 7. 测试与验证

- `./build.sh test`：**52 个用例全部通过**（最近一次运行：`测试总计 52 个，通过 52 个，失败 0 个`，退出码 0）。
  测试不与被测代码共用断言/运行逻辑；HTTP 测试在随机端口启动真实 `HttpServer` 并用 JDK `HttpClient` 打真实请求。
- `gradle runTests`：同样 52/52 通过，`BUILD SUCCESSFUL`。
- `./build.sh demo`：八幕场景自检全部通过，退出码 0。
- 对运行中的服务用 curl 完成了「登记→合同→报送核对→历史预置→超限排展 409→预警查询」真实链路验证。
- 已做干净环境验证：`./build.sh clean && ./build.sh test` 从零编译通过。

测试刻意覆盖的边界：80% 预警线恰好等于（96 000）与低于（95 999）；恰好等于年度上限
（120 000 不算超限、不触发休养）与严格超过（120 001 / 122 400）；休养到期前一天阻断、
满期当日放行；合同容差边界（50 lx + 10% → 55，55 合格、55.01 越限）；均分轮转残差总和精确；
跨年段按日期归年；已排期展览的承诺量合并计入预测；册页单开超限不影响其他开。
