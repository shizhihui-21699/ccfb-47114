package com.museum.exhibit.test;

import com.museum.exhibit.web.ExhibitHttpServer;
import com.museum.exhibit.web.Json;
import com.museum.exhibit.service.MuseumExhibitService;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import static com.museum.exhibit.test.Assertions.assertEquals;
import static com.museum.exhibit.test.Assertions.assertTrue;

/** 端到端 HTTP 接口测试：在随机端口启动内置服务，用 JDK HttpClient 打真实请求。 */
class HttpApiTest {

    private static final class Ctx implements AutoCloseable {
        final ExhibitHttpServer server;
        final HttpClient client;
        final String base;

        Ctx(MuseumExhibitService svc) throws Exception {
            this.server = new ExhibitHttpServer(svc, 0);
            this.server.start();
            this.client = HttpClient.newHttpClient();
            this.base = "http://127.0.0.1:" + server.actualPort();
        }

        HttpResponse<String> get(String path) throws Exception {
            return client.send(HttpRequest.newBuilder(URI.create(base + path)).GET().build(),
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        }

        HttpResponse<String> post(String path, String json) throws Exception {
            HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(base + path))
                    .header("Content-Type", "application/json; charset=utf-8");
            if (json == null || json.isEmpty()) {
                b.POST(HttpRequest.BodyPublishers.noBody());
            } else {
                b.POST(HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8));
            }
            return client.send(b.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        }

        @Override
        public void close() {
            server.stop();
        }
    }

    @Test
    void healthAndPolicyExposeIndustryGrades() throws Exception {
        try (Ctx ctx = new Ctx(TestSupport.serviceWithClock(TestSupport.clock()))) {
            HttpResponse<String> health = ctx.get("/health");
            assertEquals(200, health.statusCode());
            assertTrue(health.body().contains("\"status\":\"ok\""), health.body());

            HttpResponse<String> policy = ctx.get("/api/policy");
            assertEquals(200, policy.statusCode());
            assertTrue(policy.body().contains("PAPER_TEXTILE"));
            assertTrue(policy.body().contains("120000"));
            assertTrue(policy.body().contains("\"restYearsAfterOverLimit\":3"));
        }
    }

    @Test
    void artifactExhibitionFlowThroughHttp() throws Exception {
        try (Ctx ctx = new Ctx(TestSupport.serviceWithClock(TestSupport.clock()))) {
            HttpResponse<String> reg = ctx.post("/api/catalog/artifacts",
                    "{\"id\":\"ART-1\",\"name\":\"纸本设色画卷\",\"category\":\"纸本书画\"}");
            assertEquals(201, reg.statusCode(), reg.body());
            assertTrue(reg.body().contains("PAPER_TEXTILE"));
            assertTrue(reg.body().contains("\"maxCaseIlluminanceLux\":50"));

            String schedule = """
                    {"id":"EXH-1","title":"笔墨华章特展","venueName":"本馆一号厅","venueType":"LOCAL",
                     "startDate":"2026-03-01","endDate":"2026-03-31","loanContractId":null,
                     "segments":[{"subjectId":"ART-1","date":"2026-03-15","lux":45,"openHours":240}]}
                    """;
            HttpResponse<String> sch = ctx.post("/api/exhibitions", schedule);
            assertEquals(201, sch.statusCode(), sch.body());
            assertTrue(sch.body().contains("\"status\":\"PLANNED\""));

            assertEquals(200, ctx.post("/api/exhibitions/EXH-1/start", "").statusCode());
            HttpResponse<String> done = ctx.post("/api/exhibitions/EXH-1/complete", "");
            assertEquals(200, done.statusCode(), done.body());
            assertTrue(done.body().contains("\"status\":\"COMPLETED\""));

            HttpResponse<String> acc = ctx.get("/api/accounts/ART-1?year=2026");
            assertEquals(200, acc.statusCode());
            assertTrue(acc.body().contains("\"accumulatedLuxHours\":10800"), acc.body());

            HttpResponse<String> list = ctx.get("/api/exhibitions");
            assertTrue(list.body().contains("EXH-1"));
        }
    }

    @Test
    void albumRegistrationAndPerLeafAccountsViaHttp() throws Exception {
        try (Ctx ctx = new Ctx(TestSupport.serviceWithClock(TestSupport.clock()))) {
            String album = """
                    {"id":"ALB-1","name":"花卉册","category":"纸本册页",
                     "leaves":[{"id":"P1","name":"第一开"},{"id":"P2","name":"第二开"}]}
                    """;
            HttpResponse<String> reg = ctx.post("/api/catalog/albums", album);
            assertEquals(201, reg.statusCode(), reg.body());
            assertTrue(reg.body().contains("ALBUM_LEAF"));

            String show = """
                    {"id":"EXH-A","title":"册页轮展","venueName":"本馆","venueType":"LOCAL",
                     "segments":[
                       {"subjectId":"P1","date":"2026-05-01","lux":50,"openHours":50},
                       {"subjectId":"P2","date":"2026-05-01","lux":50,"openHours":30}]}
                    """;
            assertEquals(201, ctx.post("/api/exhibitions", show).statusCode());
            ctx.post("/api/exhibitions/EXH-A/start", "");
            ctx.post("/api/exhibitions/EXH-A/complete", "");

            HttpResponse<String> p1 = ctx.get("/api/accounts/P1?year=2026");
            assertTrue(p1.body().contains("\"accumulatedLuxHours\":2500"), p1.body());
            HttpResponse<String> p2 = ctx.get("/api/accounts/P2?year=2026");
            assertTrue(p2.body().contains("\"accumulatedLuxHours\":1500"), p2.body());
        }
    }

    @Test
    void loanContractReportReconciliationViaHttp() throws Exception {
        try (Ctx ctx = new Ctx(TestSupport.serviceWithClock(TestSupport.clock()))) {
            ctx.post("/api/catalog/artifacts",
                    "{\"id\":\"ART-L\",\"name\":\"织绣龙袍\",\"category\":\"织绣刺绣\"}");
            String contract = """
                    {"id":"C-1","exhibitionId":"EXH-L","externalVenue":"外馆甲博物馆",
                     "agreedLux":50,"tolerancePercent":0,
                     "startDate":"2026-09-01","endDate":"2026-11-30","subjectIds":["ART-L"]}
                    """;
            HttpResponse<String> c = ctx.post("/api/loans/contracts", contract);
            assertEquals(201, c.statusCode(), c.body());

            String report = """
                    {"id":"R-1","contractId":"C-1","reportedAt":"2026-12-01",
                     "readings":[46,49,52,57]}
                    """;
            HttpResponse<String> r = ctx.post("/api/loans/reports", report);
            assertEquals(200, r.statusCode(), r.body());
            assertTrue(r.body().contains("\"withinContract\":false"), r.body());
            assertTrue(r.body().contains("\"maxReportedLux\":57"), r.body());
            assertTrue(r.body().contains("\"averageReportedLux\":51.0000"), r.body());

            HttpResponse<String> cg = ctx.get("/api/loans/contracts/C-1");
            assertEquals(200, cg.statusCode());
            assertTrue(cg.body().contains("latestCheck"));
            assertTrue(cg.body().contains("\"withinContract\":false"));
            HttpResponse<String> warnings = ctx.get("/api/warnings?year=2026");
            assertTrue(warnings.body().contains("CONTRACT_ILLUMINANCE_MISMATCH"), warnings.body());
        }
    }

    @Test
    void restBlockReturns409AndNotFoundReturns404() throws Exception {
        try (Ctx ctx = new Ctx(TestSupport.serviceWithClock(TestSupport.clock()))) {
            ctx.post("/api/catalog/artifacts",
                    "{\"id\":\"ART-R\",\"name\":\"纸本\",\"category\":\"纸本书画\"}");
            HttpResponse<String> hist = ctx.post("/api/exposure/historical",
                    "{\"subjectId\":\"ART-R\",\"date\":\"2026-12-03\",\"lux\":122400,\"openHours\":1}");
            assertEquals(200, hist.statusCode(), hist.body());

            HttpResponse<String> rest = ctx.get("/api/rest/ART-R");
            assertEquals(200, rest.statusCode());
            assertTrue(rest.body().contains("\"inRest\":true"), rest.body());
            assertTrue(rest.body().contains("2029-12-03"), rest.body());

            String future = """
                    {"id":"EXH-2027","title":"未来展","venueName":"本馆","venueType":"LOCAL",
                     "segments":[{"subjectId":"ART-R","date":"2027-03-01","lux":50,"openHours":100}]}
                    """;
            HttpResponse<String> blocked = ctx.post("/api/exhibitions", future);
            assertEquals(409, blocked.statusCode(), blocked.body());
            assertTrue(blocked.body().contains("PLANNING_REJECTED"));
            assertTrue(blocked.body().contains("2029-12-03"));

            HttpResponse<String> missing = ctx.get("/api/catalog/subjects/NOPE");
            assertEquals(404, missing.statusCode());
            assertTrue(missing.body().contains("NOT_FOUND"));

            HttpResponse<String> badJson = ctx.post("/api/exhibitions", "{not json");
            assertEquals(400, badJson.statusCode());
        }
    }

    @Test
    void jsonParserHandlesNestedStructuresAndEscapes() {
        Map<String, Object> parsed = Json.parseObject(
                "{\"a\":1,\"b\":[1,2.5,\"x\\\"y\"],\"c\":{\"d\":true,\"e\":null}}");
        assertEquals(new java.math.BigDecimal("1"), parsed.get("a"));
        @SuppressWarnings("unchecked")
        java.util.List<Object> b = (java.util.List<Object>) parsed.get("b");
        assertEquals(new java.math.BigDecimal("2.5"), b.get(1));
        assertEquals("x\"y", b.get(2));
        @SuppressWarnings("unchecked")
        Map<String, Object> c = (Map<String, Object>) parsed.get("c");
        assertEquals(Boolean.TRUE, c.get("d"));
        assertEquals(null, c.get("e"));
        assertTrue(Json.write(Map.of("msg", "a\nb\u0001")).contains("\\n"));
    }
}
