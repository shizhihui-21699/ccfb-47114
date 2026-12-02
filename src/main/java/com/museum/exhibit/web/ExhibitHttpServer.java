package com.museum.exhibit.web;

import com.museum.exhibit.domain.MuseumBusinessException;
import com.museum.exhibit.domain.LightSensitivityGrade;
import com.museum.exhibit.domain.NotFoundException;
import com.museum.exhibit.domain.PlanningRejectedException;
import com.museum.exhibit.domain.PolicyConfig;
import com.museum.exhibit.domain.ValidationException;
import com.museum.exhibit.service.MuseumExhibitService;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;

/**
 * 基于 JDK 内置 {@link HttpServer} 的零依赖 REST 服务，
 * 把 {@link MuseumExhibitService} 的领域能力暴露为 JSON 接口。
 *
 * <p>接口一览：</p>
 * <pre>
 * GET  /health
 * GET  /api/policy
 * POST /api/catalog/artifacts
 * POST /api/catalog/albums
 * GET  /api/catalog/subjects/{id}
 * GET  /api/catalog/albums/{id}
 * GET  /api/accounts?year=2026
 * GET  /api/accounts/{subjectId}?year=2026
 * GET  /api/rest/{subjectId}
 * POST /api/exhibitions/plan
 * POST /api/exhibitions
 * GET  /api/exhibitions
 * GET  /api/exhibitions/{id}
 * POST /api/exhibitions/{id}/start
 * POST /api/exhibitions/{id}/complete            (body 可选 {"segments":[...]})
 * POST /api/exhibitions/{id}/settle-loan         (body {"reportId":"..."})
 * POST /api/exhibitions/{id}/cancel
 * POST /api/loans/contracts
 * POST /api/loans/reports
 * GET  /api/loans/contracts/{id}
 * GET  /api/warnings?year=2026
 * POST /api/exposure/historical
 * </pre>
 */
public class ExhibitHttpServer {

    private final MuseumExhibitService service;
    private final int requestedPort;
    private HttpServer server;
    private ExecutorService executor;

    public ExhibitHttpServer(MuseumExhibitService service, int port) {
        this.service = service;
        this.requestedPort = port;
    }

    public static void main(String[] args) throws Exception {
        int port = args.length > 0 ? Integer.parseInt(args[0].trim())
                : Integer.parseInt(System.getenv().getOrDefault("PORT", "8080"));
        ExhibitHttpServer http = new ExhibitHttpServer(new MuseumExhibitService(), port);
        http.start();
        System.out.println("博物馆文物出展受光管理服务已启动: http://127.0.0.1:" + http.actualPort());
        System.out.println("健康检查: curl http://127.0.0.1:" + http.actualPort() + "/health");
        CountDownLatch latch = new CountDownLatch(1);
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            http.stop();
            latch.countDown();
        }));
        latch.await();
    }

    public void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", requestedPort), 0);
        server.createContext("/", this::handle);
        // 守护线程池：测试中关闭 server 后残留空闲线程不会阻止 JVM 退出
        ThreadFactory daemonFactory = r -> {
            Thread t = new Thread(r, "museum-http-" + System.identityHashCode(r));
            t.setDaemon(true);
            return t;
        };
        executor = Executors.newFixedThreadPool(4, daemonFactory);
        server.setExecutor(executor);
        server.start();
    }

    public void stop() {
        if (server != null) {
            server.stop(1);
        }
        if (executor != null) {
            executor.shutdownNow();
        }
    }

    public int actualPort() {
        return server.getAddress().getPort();
    }

    // ------------------------------------------------------------------
    // 路由
    // ------------------------------------------------------------------

    private void handle(HttpExchange ex) {
        try {
            addCorsHeaders(ex);
            String method = ex.getRequestMethod();
            String path = ex.getRequestURI().getPath();
            if ("OPTIONS".equalsIgnoreCase(method)) {
                sendNoContent(ex, 204);
                return;
            }
            String body = readBody(ex);
            Map<String, Object> jsonBody = body.isBlank() ? Map.of() : Json.parseObject(body);
            String query = ex.getRequestURI().getRawQuery() == null ? "" : ex.getRequestURI().getRawQuery();
            Map<String, String> queryParams = parseQuery(query);

            RouteResult result = route(method, path, queryParams, jsonBody);
            sendJson(ex, result.status, result.body);
        } catch (PlanningRejectedException e) {
            Map<String, Object> err = new LinkedHashMap<>();
            err.put("error", "PLANNING_REJECTED");
            err.put("message", e.getMessage());
            err.put("blockers", e.blockers());
            sendJsonSafe(ex, 409, err);
        } catch (NotFoundException e) {
            sendJsonSafe(ex, 404, errorBody("NOT_FOUND", e.getMessage()));
        } catch (ValidationException | IllegalArgumentException e) {
            sendJsonSafe(ex, 400, errorBody("BAD_REQUEST", e.getMessage()));
        } catch (IllegalStateException e) {
            sendJsonSafe(ex, 409, errorBody("ILLEGAL_STATE", e.getMessage()));
        } catch (MuseumBusinessException e) {
            sendJsonSafe(ex, 409, errorBody("BUSINESS_RULE", e.getMessage()));
        } catch (Throwable t) {
            t.printStackTrace();
            sendJsonSafe(ex, 500, errorBody("INTERNAL_ERROR", t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage()));
        } finally {
            ex.close();
        }
    }

    private RouteResult route(String method, String path, Map<String, String> q, Map<String, Object> b) {
        List<String> p = splitPath(path);

        if ("GET".equals(method) && p.size() == 1 && "health".equals(p.get(0))) {
            return ok(Map.of("status", "ok", "service", "museum-exhibit-light",
                    "today", service.today().toString()));
        }

        if ("GET".equals(method) && p.size() == 2 && "api".equals(p.get(0)) && "policy".equals(p.get(1))) {
            return ok(policyView());
        }

        // 藏品/册页登记与查询
        if ("POST".equals(method) && path.equals("/api/catalog/artifacts")) {
            var a = service.registerArtifact(artifactCommand(b));
            return created(Views.subject(a));
        }
        if ("POST".equals(method) && path.equals("/api/catalog/albums")) {
            var album = service.registerAlbum(albumCommand(b));
            return created(Views.album(album));
        }
        if ("GET".equals(method) && p.size() == 4 && "api".equals(p.get(0))
                && "catalog".equals(p.get(1)) && "subjects".equals(p.get(2))) {
            return ok(Views.subject(service.subject(p.get(3))));
        }
        if ("GET".equals(method) && p.size() == 4 && "api".equals(p.get(0))
                && "catalog".equals(p.get(1)) && "albums".equals(p.get(2))) {
            return ok(Views.album(service.album(p.get(3))));
        }

        // 台账/用量/休养
        if ("GET".equals(method) && path.equals("/api/accounts")) {
            int year = Integer.parseInt(q.getOrDefault("year", String.valueOf(service.today().getYear())));
            List<Object> list = new ArrayList<>();
            service.allUsage(year).forEach(u -> list.add(Views.usage(u)));
            return ok(Map.of("year", year, "accounts", list));
        }
        if ("GET".equals(method) && p.size() == 3 && "api".equals(p.get(0)) && "accounts".equals(p.get(1))) {
            int year = Integer.parseInt(q.getOrDefault("year", String.valueOf(service.today().getYear())));
            return ok(Views.usage(service.usage(p.get(2), year)));
        }
        if ("GET".equals(method) && p.size() == 3 && "api".equals(p.get(0)) && "rest".equals(p.get(1))) {
            String subjectId = p.get(2);
            var rest = service.restRecord(subjectId);
            if (rest == null) {
                return ok(Map.of("subjectId", subjectId, "inRest", false, "restRecord", null));
            }
            Map<String, Object> view = Views.rest(rest, service);
            view.put("inRest", service.isInRest(subjectId));
            return ok(view);
        }

        // 展览
        if ("POST".equals(method) && path.equals("/api/exhibitions/plan")) {
            return ok(Views.plan(service.planExhibition(exhibitionCommand(b))));
        }
        if ("POST".equals(method) && path.equals("/api/exhibitions")) {
            return created(Views.exhibition(service.scheduleExhibition(exhibitionCommand(b))));
        }
        if ("GET".equals(method) && path.equals("/api/exhibitions")) {
            List<Object> list = new ArrayList<>();
            service.exhibitions().forEach(e -> list.add(Views.exhibition(e)));
            return ok(Map.of("exhibitions", list));
        }
        if ("GET".equals(method) && p.size() == 3 && "api".equals(p.get(0)) && "exhibitions".equals(p.get(1))) {
            return ok(Views.exhibition(service.exhibition(p.get(2))));
        }
        if ("POST".equals(method) && p.size() == 4 && "api".equals(p.get(0))
                && "exhibitions".equals(p.get(1)) && "start".equals(p.get(3))) {
            return ok(Views.exhibition(service.startExhibition(p.get(2))));
        }
        if ("POST".equals(method) && p.size() == 4 && "api".equals(p.get(0))
                && "exhibitions".equals(p.get(1)) && "complete".equals(p.get(3))) {
            if (b.containsKey("segments")) {
                return ok(Views.exhibition(service.completeExhibition(p.get(2), segmentCommands(Json.objects(b, "segments")))));
            }
            return ok(Views.exhibition(service.completeExhibition(p.get(2))));
        }
        if ("POST".equals(method) && p.size() == 4 && "api".equals(p.get(0))
                && "exhibitions".equals(p.get(1)) && "settle-loan".equals(p.get(3))) {
            String reportId = Json.strRequired(b, "reportId");
            return ok(Views.exhibition(service.settleLoanWithReport(p.get(2), reportId)));
        }
        if ("POST".equals(method) && p.size() == 4 && "api".equals(p.get(0))
                && "exhibitions".equals(p.get(1)) && "cancel".equals(p.get(3))) {
            return ok(Views.exhibition(service.cancelExhibition(p.get(2))));
        }

        // 借展合同与报送核对
        if ("POST".equals(method) && path.equals("/api/loans/contracts")) {
            return created(Views.contract(service.registerContract(contractCommand(b))));
        }
        if ("POST".equals(method) && path.equals("/api/loans/reports")) {
            return ok(Views.check(service.submitIlluminanceReport(reportCommand(b))));
        }
        if ("GET".equals(method) && p.size() == 4 && "api".equals(p.get(0))
                && "loans".equals(p.get(1)) && "contracts".equals(p.get(2))) {
            String contractId = p.get(3);
            com.museum.exhibit.domain.LoanContract contract = service.store().contracts().get(contractId);
            if (contract == null) {
                throw new NotFoundException("借展合同不存在: " + contractId);
            }
            Map<String, Object> view = new LinkedHashMap<>(Views.contract(contract));
            try {
                view.put("latestCheck", Views.check(service.latestCheck(contractId)));
            } catch (NotFoundException ignored) {
                view.put("latestCheck", null);
            }
            return ok(view);
        }

        // 预警与历史导入
        if ("GET".equals(method) && path.equals("/api/warnings")) {
            Integer year = q.containsKey("year") ? Integer.parseInt(q.get("year")) : null;
            List<Object> list = new ArrayList<>();
            service.warnings(year).forEach(w -> list.add(Views.warning(w)));
            return ok(Map.of("warnings", list));
        }
        if ("POST".equals(method) && path.equals("/api/exposure/historical")) {
            String subjectId = Json.strRequired(b, "subjectId");
            var usage = service.recordHistoricalExposure(subjectId, Json.date(b, "date"),
                    Json.bd(b, "lux"), Json.bd(b, "openHours"), Json.str(b, "reference"));
            return ok(Views.usage(usage));
        }

        return new RouteResult(404, Map.of("error", "NOT_FOUND", "message", "无此接口: " + method + " " + path));
    }

    private Map<String, Object> policyView() {
        PolicyConfig p = service.policy();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("warningRatio", p.warningRatio());
        m.put("contractTolerancePercent", p.contractTolerancePercent());
        m.put("restYearsAfterOverLimit", p.restYearsAfterOverLimit());
        m.put("blockPlanningWhenProjectedOverCap", p.blockPlanningWhenProjectedOverCap());
        List<Object> grades = new ArrayList<>();
        for (LightSensitivityGrade g : LightSensitivityGrade.values()) {
            grades.add(Views.grade(g));
        }
        m.put("lightGrades", grades);
        return m;
    }

    // ------------------------------------------------------------------
    // 命令映射
    // ------------------------------------------------------------------

    private MuseumExhibitService.RegisterArtifactCommand artifactCommand(Map<String, Object> b) {
        return new MuseumExhibitService.RegisterArtifactCommand(
                Json.strRequired(b, "id"), Json.strRequired(b, "name"),
                Json.str(b, "category"), Json.str(b, "grade"));
    }

    private MuseumExhibitService.RegisterAlbumCommand albumCommand(Map<String, Object> b) {
        List<MuseumExhibitService.LeafCommand> leaves = new ArrayList<>();
        for (Map<String, Object> lm : Json.objects(b, "leaves")) {
            leaves.add(new MuseumExhibitService.LeafCommand(Json.strRequired(lm, "id"), Json.str(lm, "name")));
        }
        return new MuseumExhibitService.RegisterAlbumCommand(
                Json.strRequired(b, "id"), Json.strRequired(b, "name"),
                Json.str(b, "category"), leaves);
    }

    private List<MuseumExhibitService.SegmentCommand> segmentCommands(List<Map<String, Object>> list) {
        List<MuseumExhibitService.SegmentCommand> result = new ArrayList<>();
        for (Map<String, Object> m : list) {
            result.add(new MuseumExhibitService.SegmentCommand(
                    Json.strRequired(m, "subjectId"), Json.date(m, "date"),
                    Json.bd(m, "lux"), Json.bd(m, "openHours"), Json.str(m, "source")));
        }
        return result;
    }

    private MuseumExhibitService.ScheduleExhibitionCommand exhibitionCommand(Map<String, Object> b) {
        return new MuseumExhibitService.ScheduleExhibitionCommand(
                Json.strRequired(b, "id"), Json.strRequired(b, "title"),
                Json.str(b, "venueName"), Json.str(b, "venueType"),
                Json.date(b, "startDate"), Json.date(b, "endDate"),
                Json.str(b, "loanContractId"),
                segmentCommands(Json.objects(b, "segments")));
    }

    private MuseumExhibitService.ContractCommand contractCommand(Map<String, Object> b) {
        return new MuseumExhibitService.ContractCommand(
                Json.strRequired(b, "id"), Json.str(b, "exhibitionId"), Json.str(b, "externalVenue"),
                Json.bd(b, "agreedLux"),
                b.containsKey("tolerancePercent") ? Json.bd(b, "tolerancePercent") : null,
                Json.date(b, "startDate"), Json.date(b, "endDate"),
                Json.strings(b, "subjectIds"));
    }

    private MuseumExhibitService.ReportCommand reportCommand(Map<String, Object> b) {
        return new MuseumExhibitService.ReportCommand(
                Json.str(b, "id"), Json.strRequired(b, "contractId"),
                Json.date(b, "reportedAt"), Json.bigDecimals(b, "readings"));
    }

    // ------------------------------------------------------------------
    // HTTP 基础
    // ------------------------------------------------------------------

    private record RouteResult(int status, Object body) {
    }

    private static RouteResult ok(Object body) {
        return new RouteResult(200, body);
    }

    private static RouteResult created(Object body) {
        return new RouteResult(201, body);
    }

    private static Map<String, Object> errorBody(String code, String message) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("error", code);
        m.put("message", message);
        return m;
    }

    private static List<String> splitPath(String path) {
        List<String> parts = new ArrayList<>();
        for (String seg : path.split("/")) {
            if (!seg.isEmpty()) {
                parts.add(seg);
            }
        }
        return parts;
    }

    private static Map<String, String> parseQuery(String query) {
        Map<String, String> map = new LinkedHashMap<>();
        if (query == null || query.isBlank()) {
            return map;
        }
        for (String pair : query.split("&")) {
            int eq = pair.indexOf('=');
            String k = eq < 0 ? pair : pair.substring(0, eq);
            String v = eq < 0 ? "" : pair.substring(eq + 1);
            map.put(java.net.URLDecoder.decode(k, StandardCharsets.UTF_8),
                    java.net.URLDecoder.decode(v, StandardCharsets.UTF_8));
        }
        return map;
    }

    private static String readBody(HttpExchange ex) throws IOException {
        byte[] bytes = ex.getRequestBody().readAllBytes();
        return new String(bytes, StandardCharsets.UTF_8);
    }

    private static void addCorsHeaders(HttpExchange ex) {
        ex.getResponseHeaders().set("Access-Control-Allow-Origin", "*");
        ex.getResponseHeaders().set("Access-Control-Allow-Methods", "GET,POST,OPTIONS");
        ex.getResponseHeaders().set("Access-Control-Allow-Headers", "Content-Type");
    }

    private void sendJson(HttpExchange ex, int status, Object body) {
        try {
            sendJsonSafe(ex, status, body);
        } catch (Exception e) {
            // 响应已开始时无法再改状态码
            e.printStackTrace();
        }
    }

    private void sendJsonSafe(HttpExchange ex, int status, Object body) {
        try {
            byte[] bytes = Json.write(body).getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
            ex.sendResponseHeaders(status, bytes.length);
            try (OutputStream os = ex.getResponseBody()) {
                os.write(bytes);
            }
        } catch (IOException e) {
            throw new RuntimeException("写出 HTTP 响应失败", e);
        }
    }

    private void sendNoContent(HttpExchange ex, int status) throws IOException {
        ex.sendResponseHeaders(status, -1);
        ex.close();
    }
}
