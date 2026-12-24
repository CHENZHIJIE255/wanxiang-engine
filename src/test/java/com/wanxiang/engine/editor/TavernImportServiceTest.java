package com.wanxiang.engine.editor;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanxiang.engine.editor.draft.DraftService;
import com.wanxiang.engine.editor.draft.TavernImportService;
import com.wanxiang.engine.service.LocalLogService;
import com.wanxiang.engine.service.scenario.ScenarioRuntimePaths;
import org.apache.commons.imaging.formats.png.AbstractPngText;
import org.apache.commons.imaging.formats.png.PngImageParser;
import org.apache.commons.imaging.formats.png.PngImagingParameters;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TavernImportServiceTest {

    private final ObjectMapper om = new ObjectMapper();
    private ScenarioRuntimePaths paths;
    private DraftService draftService;
    private TavernImportService svc;

    @BeforeEach
    void setUp(@TempDir Path dir) throws Exception {
        Path libraryRoot = dir.resolve("scenarios");
        Path runtimeRoot = dir.resolve("runtime");
        Files.createDirectories(libraryRoot);
        Files.createDirectories(runtimeRoot);
        paths = new ScenarioRuntimePaths(libraryRoot.toString(), "", runtimeRoot.toString(), "", "", "");
        LocalLogService logs = new LocalLogService(om, new com.wanxiang.engine.service.store.LocalFileStore());
        ReflectionTestUtils.setField(logs, "logsDir", dir.resolve("logs").toString());
        draftService = new DraftService(paths, om, logs);
        svc = new TavernImportService(draftService, om, paths, logs);
    }

    private String newDraft() throws Exception {
        return String.valueOf(draftService.createDraft(Map.of("mode", "blank", "name", "Tavern Test", "language", "zh-CN")).get("draftId"));
    }

    private String v2Card(String name, String extraBookEntries) {
        return """
                {
                  "spec": "chara_card_v2",
                  "spec_version": "2.0",
                  "data": {
                    "name": "%s",
                    "description": "一位来自酒馆的侦探。\\n擅长观察。",
                    "personality": "冷静、谨慎",
                    "scenario": "雨夜的伦敦",
                    "first_mes": "你终于来了。",
                    "mes_example": "<START>\\n{{user}}: 你好\\n{{char}}: 你好。",
                    "character_book": {
                      "name": "侦探世界书",
                      "entries": [
                        {"keys": ["钟楼", "教堂"], "content": "城中心的钟楼每晚都会敲响十三下。", "enabled": true},
                        {"keys": ["禁用"], "content": "这条不应导入", "enabled": false}
                        %s
                      ]
                    }
                  }
                }
                """.formatted(name, extraBookEntries);
    }

    @Test
    @SuppressWarnings("unchecked")
    void importsV2JsonCardAndEmbeddedWorldbookAsFacts() throws Exception {
        String draftId = newDraft();
        StringBuilder longText = new StringBuilder();
        for (int i = 0; i < 200; i++) longText.append("第").append(i).append("段长文内容。");
        String longEntry = ",{\"keys\":[\"长文\"],\"content\":\"" + longText + "\",\"enabled\":true}";
        String json = v2Card("测试角色", longEntry);
        Map<String, Object> res = svc.importFile(draftId, "card.json", json.getBytes(StandardCharsets.UTF_8), "AI", true, "");
        assertEquals("both", res.get("kind"));
        Map<String, Object> ch = (Map<String, Object>) res.get("character");
        String id = String.valueOf(ch.get("id"));
        assertTrue(Files.isRegularFile(paths.draftDir(draftId).resolve("characters/" + id + "/public.json")));
        JsonNode pub = om.readTree(paths.draftDir(draftId).resolve("characters/" + id + "/public.json").toFile());
        assertEquals("测试角色", pub.path("name").asText());
        JsonNode sec = om.readTree(paths.draftDir(draftId).resolve("characters/" + id + "/secret.json").toFile());
        assertTrue(sec.path("data").path("persona").asText().contains("## 性格"));
        assertTrue(sec.path("data").path("persona").asText().contains("一位来自酒馆的侦探"));
        assertTrue(sec.path("data").path("persona").asText().contains("雨夜的伦敦"));
        assertTrue(sec.path("data").path("examples").asText().contains("你终于来了"));
        int factsAdded = ((Number) res.get("factsAdded")).intValue();
        assertTrue(factsAdded >= 3, "factsAdded=" + factsAdded + " (normal + split long entry)");
        JsonNode world = om.readTree(paths.draftDir(draftId).resolve("world/world.json").toFile());
        boolean found = false;
        for (JsonNode f : world.path("facts")) {
            if (f.path("text").asText().contains("钟楼每晚")) {
                found = f.path("keywords").toString().contains("钟楼") && f.path("keywords").toString().contains("教堂");
            }
        }
        assertTrue(found);
        assertFalse(world.toString().contains("这条不应导入"));
        assertTrue(draftService.validate(draftId).isValid(), () -> "errors=" + draftService.validate(draftId).getErrors());
    }

    @Test
    @SuppressWarnings("unchecked")
    void importsCharacterCardFromPngTextChunk() throws Exception {
        String draftId = newDraft();
        String cardJson = v2Card("PNG角色", "");
        BufferedImage img = new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB);
        PngImagingParameters params = new PngImagingParameters();
        params.setTextChunks(List.of(new AbstractPngText.Text("chara",
                Base64.getEncoder().encodeToString(cardJson.getBytes(StandardCharsets.UTF_8)))));
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        new PngImageParser().writeImage(img, out, params);
        byte[] png = out.toByteArray();
        assertTrue(png.length > 8 && png[0] == (byte) 0x89);

        Map<String, Object> res = svc.importFile(draftId, "card.png", png, "PLAYER", true, "自定义定位");
        Map<String, Object> ch = (Map<String, Object>) res.get("character");
        assertNotNull(ch);
        assertEquals("PLAYER", ch.get("control"));
        assertEquals("自定义定位", ch.get("role"));
        JsonNode pub = om.readTree(paths.draftDir(draftId).resolve("characters/" + ch.get("id") + "/public.json").toFile());
        assertEquals("PNG角色", pub.path("name").asText());
        assertEquals("PLAYER", pub.path("control").asText());
        assertTrue(draftService.validate(draftId).isValid());
    }

    @Test
    void importsStandaloneWorldInfoAndExportsBothFormats() throws Exception {
        String draftId = newDraft();
        String worldInfo = """
                {
                  "entries": {
                    "0": {"uid": 0, "key": ["旧港"], "content": "旧港的灯塔早已熄灭。", "disable": false},
                    "1": {"uid": 1, "key": ["废稿"], "content": "不应导入", "disable": true}
                  }
                }
                """;
        Map<String, Object> res = svc.importFile(draftId, "world.json", worldInfo.getBytes(StandardCharsets.UTF_8), null, null, null);
        assertEquals("worldbook", res.get("kind"));
        assertEquals(1, ((Number) res.get("factsAdded")).intValue());
        assertEquals(1, ((Number) res.get("entriesSkipped")).intValue());
        String exported = svc.exportWorldbook(draftId);
        JsonNode ex = om.readTree(exported);
        assertTrue(ex.path("entries").size() >= 1);
        assertTrue(exported.contains("旧港的灯塔早已熄灭"));
        assertFalse(exported.contains("不应导入"));

        String card = svc.exportCharacterCard(draftId, "c_hero");
        JsonNode cardJson = om.readTree(card);
        assertEquals("chara_card_v2", cardJson.path("spec").asText());
        assertTrue(cardJson.path("data").has("character_book"));
    }

    @Test
    void rejectsUnsupportedFiles() throws Exception {
        String draftId = newDraft();
        assertThrows(IllegalArgumentException.class,
                () -> svc.importFile(draftId, "plain.json", "{\"hello\":\"world\"}".getBytes(StandardCharsets.UTF_8), null, null, null));
    }
}
