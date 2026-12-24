package com.wanxiang.engine.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:wanxiang_api_contract;DB_CLOSE_DELAY=-1;NON_KEYWORDS=DAY,HOUR,MINUTE",
        "spring.jpa.hibernate.ddl-auto=validate",
        "wanxiang.llm.mock=true"
})
@AutoConfigureMockMvc
class ApiContractIntegrationTest {

    private static Path tempRoot;

    @DynamicPropertySource
    static void dirs(DynamicPropertyRegistry registry) throws Exception {
        tempRoot = Files.createTempDirectory("wanxiang-api-contract-");
        Path scenarios = tempRoot.resolve("scenarios");
        copyTree(Paths.get("scenarios/timecop_1924"), scenarios.resolve("timecop_1924"));
        registry.add("wanxiang.scenarios-dir", () -> scenarios.toString());
        registry.add("wanxiang.scenario-dir", () -> scenarios.resolve("timecop_1924").toString());
        registry.add("wanxiang.runtime-dir", () -> tempRoot.resolve("runtime").toString());
        registry.add("wanxiang.logs.dir", () -> tempRoot.resolve("logs").toString());
    }

    private static void copyTree(Path src, Path dst) throws Exception {
        try (Stream<Path> walk = Files.walk(src)) {
            for (Path p : walk.toList()) {
                Path target = dst.resolve(src.relativize(p));
                if (Files.isDirectory(p)) Files.createDirectories(target);
                else {
                    Files.createDirectories(target.getParent());
                    Files.copy(p, target, StandardCopyOption.REPLACE_EXISTING);
                }
            }
        }
    }

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper om;
    @Autowired ApiInfoService apiInfoService;
    @Autowired RequestMappingHandlerMapping handlerMapping;

    @Test
    void healthStateAndSceneEndpointsExposeStableContractsWithRequestId() throws Exception {
        mvc.perform(get("/api/health"))
                .andExpect(status().isOk())
                .andExpect(header().exists(RequestIdFilter.HEADER))
                .andExpect(jsonPath("$.status").value("ok"))
                .andExpect(jsonPath("$.engine").value("wanxiang"));

        mvc.perform(get("/api"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.endpoints['POST /api/turn/stream']", containsString("不提前推送")));

        mvc.perform(get("/api/state"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.turnNo", is(0)))
                .andExpect(jsonPath("$.data.inventory", isA(java.util.List.class)))
                .andExpect(jsonPath("$.data.lastFacts").doesNotExist());

        mvc.perform(get("/api/scene"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.turnNo", is(0)))
                .andExpect(jsonPath("$.options", isA(java.util.List.class)));

        mvc.perform(get("/api/meta"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name", not(emptyOrNullString())))
                .andExpect(jsonPath("$.nodes", greaterThan(0)));
    }

    @Test
    void defaultCorsRejectsCrossOriginPreflightAndEmitsNoAcaoHeader() throws Exception {
        mvc.perform(get("/api/health").header("Origin", "https://evil.example"))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist("Access-Control-Allow-Origin"));
        var preflight = mvc.perform(options("/api/turn")
                        .header("Origin", "https://evil.example")
                        .header("Access-Control-Request-Method", "POST"))
                .andReturn();
        assertTrue(preflight.getResponse().getStatus() >= 400 && preflight.getResponse().getStatus() < 500,
                "cross-origin preflight must be rejected by default");
        assertNull(preflight.getResponse().getHeader("Access-Control-Allow-Origin"));
    }

    @Test
    void unknownRoutesAndInvalidRequestsUseEnglishJsonErrorContract() throws Exception {
        mvc.perform(get("/api/does-not-exist"))
                .andExpect(status().isNotFound())
                .andExpect(header().exists(RequestIdFilter.HEADER))
                .andExpect(jsonPath("$.error", is("not found")));

        mvc.perform(post("/api/private-messages").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error", is("target is required")));
    }

    @Test
    void clientErrorEndpointLogsRedactedEntryWithRequestId() throws Exception {
        String requestId = "contract-test-req-1";
        String secret = "sk-client-error-secret-123456";
        mvc.perform(post("/api/logs/client-errors")
                        .header(RequestIdFilter.HEADER, requestId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(om.writeValueAsString(Map.of(
                                "message", "frontend failed token=" + secret,
                                "source", "window.error",
                                "path", "#play",
                                "stack", "Error: boom Authorization: Bearer " + secret))))
                .andExpect(status().isOk())
                .andExpect(header().string(RequestIdFilter.HEADER, requestId))
                .andExpect(jsonPath("$.ok", is(true)));

        String body = mvc.perform(get("/api/logs/errors"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertTrue(body.contains("frontend failed"), body);
        assertTrue(body.contains(requestId), body);
        assertFalse(body.contains(secret), body);
    }

    @Test
    @SuppressWarnings("unchecked")
    void apiIndexIsDerivedFromActualRoutesAndAllDescriptionsExist() {
        Map<String, Object> info = apiInfoService.apiInfo();
        Map<String, String> endpoints = (Map<String, String>) info.get("endpoints");
        Set<String> actual = new LinkedHashSet<>();
        handlerMapping.getHandlerMethods().keySet().forEach(requestInfo -> {
            var methods = requestInfo.getMethodsCondition().getMethods();
            for (String pattern : requestInfo.getPatternValues()) {
                if (!pattern.equals("/api") && !pattern.startsWith("/api/")) continue;
                if (pattern.equals("/api/debug") || pattern.startsWith("/api/debug/")) continue;
                if (methods.isEmpty()) actual.add("GET " + pattern);
                else for (RequestMethod method : methods) actual.add(method.name() + " " + pattern);
            }
        });
        assertEquals(actual, endpoints.keySet(), "apiInfo endpoint index drifted from real Spring mappings");
        assertEquals(actual, ApiInfoService.documentedKeys(), "every mapped route must have a description and no stale descriptions may remain");
        assertTrue(endpoints.values().stream().noneMatch(String::isBlank));
    }

}
