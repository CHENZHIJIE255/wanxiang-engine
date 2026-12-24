package com.wanxiang.engine.editor.draft;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.wanxiang.engine.scenario.ValidationIssue;
import com.wanxiang.engine.scenario.ValidationResult;
import com.wanxiang.engine.service.LocalLogService;
import com.wanxiang.engine.service.scenario.ScenarioRuntimePaths;
import com.wanxiang.engine.service.scenario.ScenarioValidator;
import com.wanxiang.engine.service.store.FileStore;
import lombok.extern.slf4j.Slf4j;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** 草稿发布为新剧本，从 DraftService 抽离。 */
@Slf4j
final class DraftPublishService {

    private final DraftService draftService;
    private final ScenarioRuntimePaths runtimePaths;
    private final ObjectMapper om;
    private final LocalLogService localLog;
    private final FileStore fileStore;
    private final Object publishLock = new Object();

    DraftPublishService(DraftService draftService, ScenarioRuntimePaths runtimePaths, ObjectMapper om, LocalLogService localLog) {
        this.draftService = draftService;
        this.runtimePaths = runtimePaths;
        this.om = om;
        this.localLog = localLog;
        this.fileStore = draftService.fileStore();
    }

    Map<String, Object> publish(String draftId, Map<String, Object> req) throws Exception {
        Map<String, Object> body = req == null ? Map.of() : req;
        synchronized (draftService.lockFor(draftId)) {
            ValidationResult validation = draftService.validate(draftId);
            if (!validation.isValid()) {
                String detail = validation.getErrors().stream().limit(5)
                        .map(i -> i.path().isBlank() ? i.message() : i.path() + ": " + i.message())
                        .reduce((a, b) -> a + "; " + b).orElse("");
                throw new IllegalArgumentException("Validation failed with " + validation.getErrorCount() + " error(s): " + detail);
            }
            DraftMeta meta = draftService.readMeta(draftId);
            Path draftDir = draftService.draftDir(draftId);
            JsonNode manifest = DraftPathUtils.readOrEmptyObject(om, fileStore, draftDir.resolve("scenario.json"));
            String reqName = DraftService.str(body, "name", "").trim();
            String finalName = !reqName.isEmpty() ? reqName
                    : (meta.getName() != null && !meta.getName().isBlank() ? meta.getName() : manifest.path("name").asText(draftId));
            String rawBase = DraftService.str(body, "id", "").trim();
            if (rawBase.isEmpty()) rawBase = manifest.path("scenarioId").asText("");
            if (rawBase.isBlank()) rawBase = meta.getName() == null ? "" : meta.getName();
            if (rawBase.isBlank()) rawBase = draftId;
            String baseId = ScenarioRuntimePaths.sanitizeId(rawBase);
            if (baseId.length() > 60) baseId = baseId.substring(0, 60);

            boolean keepDraft = DraftService.boolVal(body.get("keepDraft"));
            synchronized (publishLock) {
                String id = baseId;
                int suffix = 2;
                while (fileStore.exists(runtimePaths.scenarioDir(id)) || fileStore.exists(runtimePaths.perScenarioDir(id))
                        || id.equals(runtimePaths.activeScenarioId())) {
                    id = baseId + "-" + suffix++;
                }
                Path temp = runtimePaths.scenariosRoot().resolve(".publish-" + UUID.randomUUID());
                fileStore.createDirectories(temp);
                Path target = runtimePaths.scenarioDir(id);
                try {
                    DraftPathUtils.copyVisibleTree(fileStore, draftDir, temp, false);
                    ObjectNode mo = (ObjectNode) manifest;
                    mo.put("schemaVersion", mo.hasNonNull("schemaVersion") ? mo.path("schemaVersion").asInt(1) : 1);
                    mo.put("language", DraftService.normalizeLanguage(manifest.path("language").asText(""), meta.getLanguage()));
                    mo.put("scenarioId", id);
                    mo.put("name", finalName);
                    DraftPathUtils.atomicWrite(fileStore, temp.resolve("scenario.json"), om.writerWithDefaultPrettyPrinter().writeValueAsString(mo) + "\n");
                    ValidationResult recheck = ScenarioValidator.validateDetailed(fileStore, temp, om);
                    if (!recheck.isValid()) {
                        String detail = recheck.getErrors().stream().limit(5).map(ValidationIssue::message)
                                .reduce((a, b) -> a + "; " + b).orElse("");
                        throw new IllegalArgumentException("Validation failed while publishing: " + detail);
                    }
                    fileStore.createDirectories(target.getParent());
                    fileStore.move(temp, target, true, true);
                    boolean draftDeleted = false;
                    if (!keepDraft) {
                        try {
                            DraftPathUtils.deleteTree(fileStore, draftDir);
                            draftService.forgetDraftLock(draftId);
                            draftDeleted = true;
                        } catch (Exception e) {
                            log.warn("发布成功但删除草稿失败（{}）：{}", draftId, e.getMessage());
                        }
                    }
                    localLog.activity("editor", "publish_draft", DraftService.ctx("draftId", draftId, "scenarioId", id,
                            "name", finalName, "draftDeleted", draftDeleted));
                    Map<String, Object> out = new LinkedHashMap<>();
                    out.put("published", true);
                    out.put("id", id);
                    out.put("scenario", finalName);
                    out.put("name", finalName);
                    out.put("sourceDraftId", draftId);
                    out.put("warningCount", validation.getWarningCount());
                    out.put("draftDeleted", draftDeleted);
                    out.put("keptDraft", !draftDeleted);
                    return out;
                } finally {
                    DraftPathUtils.deleteTree(fileStore, temp);
                }
            }
        }
    }
}
