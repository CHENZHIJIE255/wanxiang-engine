package com.wanxiang.engine.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanxiang.engine.scenario.ValidationIssue;
import com.wanxiang.engine.scenario.ValidationResult;
import com.wanxiang.engine.service.scenario.ScenarioValidator;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class BundledScenariosTest {

    private final ObjectMapper om = new ObjectMapper();
    private final com.wanxiang.engine.service.store.FileStore fs = new com.wanxiang.engine.service.store.LocalFileStore();

    @Test
    void allBundledScenariosHaveValidStructureAndBilingualCoverage() throws Exception {
        boolean hasEnglish = false;
        boolean hasChinese = false;
        // 只校验仓库内置示例；本地发布/导入的用户剧本不在提交范围内
        List<Path> scenarios = Files.list(Path.of("scenarios"))
                .filter(Files::isDirectory)
                .filter(p -> Files.isRegularFile(p.resolve(".bundled")))
                .filter(p -> Files.isRegularFile(p.resolve("scenario.json")))
                .sorted()
                .toList();
        assertFalse(scenarios.isEmpty());
        for (Path scenario : scenarios) {
            ValidationResult result = ScenarioValidator.validateDetailed(fs, scenario, om);
            List<String> errors = result.getErrors().stream()
                    .map(i -> i.code() + " @ " + i.path() + " " + i.field() + ": " + i.message())
                    .toList();
            assertTrue(errors.isEmpty(), scenario + " has validation errors: " + errors);
            String manifest = Files.readString(scenario.resolve("scenario.json"));
            if (manifest.contains("\"language\" : \"en\"") || manifest.contains("\"language\": \"en\"")
                    || manifest.contains("\"language\":\"en\"")) {
                hasEnglish = true;
            }
            if (manifest.contains("\"language\" : \"zh-CN\"") || manifest.contains("\"language\": \"zh-CN\"")
                    || manifest.contains("\"language\":\"zh-CN\"")) {
                hasChinese = true;
            }
        }
        assertTrue(hasChinese, "Expected at least one Chinese bundled scenario");
        assertTrue(hasEnglish, "Expected at least one English bundled scenario");
    }
}
