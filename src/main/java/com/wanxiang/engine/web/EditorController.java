package com.wanxiang.engine.web;
import com.wanxiang.engine.editor.agent.AgentService;
import com.wanxiang.engine.editor.agent.AgentEventHub;
import com.wanxiang.engine.editor.draft.TavernImportService;
import com.wanxiang.engine.editor.draft.DraftPreviewService;
import com.wanxiang.engine.editor.draft.DraftMentionService;
import com.wanxiang.engine.editor.draft.DraftService;

import com.wanxiang.engine.scenario.ValidationResult;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 剧本编辑器 API：草稿 CRUD/文件/校验/修订/参考资料/AI Agent 会话/隔离试玩/发布为新剧本 */
@RestController
@RequestMapping("/api/editor")
@RequiredArgsConstructor
public class EditorController {

    private final DraftService draftService;
    private final DraftPreviewService previewService;
    private final AgentService agentService;
    private final DraftMentionService mentionService;
    private final AgentEventHub eventHub;
    private final TavernImportService tavernImportService;

    // ---- 草稿 ----

    @GetMapping("/drafts")
    public List<Map<String, Object>> listDrafts() {
        return draftService.listDrafts();
    }

    @PostMapping("/drafts")
    public Map<String, Object> createDraft(@RequestBody(required = false) Map<String, Object> body) throws Exception {
        return draftService.createDraft(body);
    }

    @GetMapping("/drafts/{draftId}")
    public Map<String, Object> getDraft(@PathVariable String draftId) {
        return draftService.getDraft(draftId);
    }

    @DeleteMapping("/drafts/{draftId}")
    public Map<String, Object> deleteDraft(@PathVariable String draftId) {
        draftService.deleteDraft(draftId);
        return Map.of("deleted", true, "draftId", draftId);
    }

    // ---- 文件 ----

    @GetMapping("/drafts/{draftId}/files")
    public List<Map<String, Object>> listFiles(@PathVariable String draftId) {
        draftService.readMeta(draftId);
        return draftService.listFiles(draftId);
    }

    @GetMapping("/drafts/{draftId}/file")
    public Map<String, Object> readFile(@PathVariable String draftId, @RequestParam String path) {
        return draftService.readFile(draftId, path);
    }

    @PostMapping("/drafts/{draftId}/file")
    public Map<String, Object> writeFile(@PathVariable String draftId, @RequestBody Map<String, Object> body) throws Exception {
        String path = body == null || body.get("path") == null ? "" : String.valueOf(body.get("path"));
        String content = body == null || body.get("content") == null ? "" : String.valueOf(body.get("content"));
        return draftService.writeFile(draftId, path, content, "manual edit", "editor");
    }

    @DeleteMapping("/drafts/{draftId}/file")
    public Map<String, Object> deleteFile(@PathVariable String draftId, @RequestParam String path) throws Exception {
        return draftService.deleteFile(draftId, path, "editor");
    }

    // ---- 校验 / 发布 ----

    @PostMapping("/drafts/{draftId}/scaffold")
    public Map<String, Object> scaffold(@PathVariable String draftId, @RequestBody Map<String, Object> body) throws Exception {
        return draftService.scaffold(draftId, body);
    }

    @PostMapping("/drafts/{draftId}/validate")
    public ValidationResult validate(@PathVariable String draftId) {
        return draftService.validate(draftId);
    }

    @PostMapping("/drafts/{draftId}/split-world")
    public Map<String, Object> splitWorld(@PathVariable String draftId) throws Exception {
        return draftService.splitWorldEntities(draftId);
    }

    @PostMapping("/drafts/{draftId}/publish")
    public Map<String, Object> publish(@PathVariable String draftId, @RequestBody(required = false) Map<String, Object> body) throws Exception {
        return draftService.publish(draftId, body);
    }

    // ---- 修订快照 ----

    @GetMapping("/drafts/{draftId}/revisions")
    public Map<String, Object> revisions(@PathVariable String draftId) {
        return draftService.listRevisions(draftId);
    }

    @PostMapping("/drafts/{draftId}/revisions/{revision}/restore")
    public Map<String, Object> restoreRevision(@PathVariable String draftId, @PathVariable int revision) throws Exception {
        return draftService.restoreRevision(draftId, revision);
    }

    @GetMapping("/drafts/{draftId}/revisions/{revision}/diff")
    public Map<String, Object> revisionDiff(@PathVariable String draftId, @PathVariable int revision,
                                            @RequestParam(required = false) Integer from) {
        return from == null ? draftService.revisionDiff(draftId, revision)
                : draftService.revisionRangeDiff(draftId, from, revision);
    }

    // ---- 参考资料（.refs，不随发布/导出） ----

    @GetMapping("/drafts/{draftId}/references")
    public List<Map<String, Object>> references(@PathVariable String draftId) {
        draftService.readMeta(draftId);
        return draftService.listReferences(draftId);
    }

    @PostMapping(value = "/drafts/{draftId}/references", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Map<String, Object> addReference(@PathVariable String draftId,
                                            @RequestParam("file") MultipartFile file) throws Exception {
        if (file == null || file.isEmpty()) throw new IllegalArgumentException("Please choose a reference file to upload");
        return draftService.addReference(draftId, file.getOriginalFilename(), file.getBytes());
    }

    @GetMapping("/drafts/{draftId}/references/content")
    public Map<String, Object> readReference(@PathVariable String draftId, @RequestParam String name) {
        draftService.readMeta(draftId);
        return draftService.readReference(draftId, name);
    }

    @DeleteMapping("/drafts/{draftId}/references")
    public Map<String, Object> deleteReference(@PathVariable String draftId, @RequestParam String name) throws Exception {
        boolean deleted = draftService.deleteReference(draftId, name);
        return Map.of("deleted", deleted, "name", name);
    }

    @PostMapping("/drafts/{draftId}/references/search")
    public Map<String, Object> searchReferences(@PathVariable String draftId, @RequestBody(required = false) Map<String, Object> body) {
        draftService.readMeta(draftId);
        String query = body == null || body.get("query") == null ? "" : String.valueOf(body.get("query"));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("query", query);
        out.put("results", draftService.searchReferences(draftId, query));
        return out;
    }

    // ---- SillyTavern 角色卡 / 世界书互操作 ----

    @PostMapping(value = "/drafts/{draftId}/tavern/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Map<String, Object> importTavern(@PathVariable String draftId,
                                            @RequestParam("file") MultipartFile file,
                                            @RequestParam(required = false) String control,
                                            @RequestParam(required = false) Boolean importBook,
                                            @RequestParam(required = false) String role) throws Exception {
        if (file == null || file.isEmpty()) throw new IllegalArgumentException("File is empty");
        if (file.getSize() > 5L * 1024 * 1024) throw new IllegalArgumentException("File exceeds the 5MB limit");
        return tavernImportService.importFile(draftId, file.getOriginalFilename(), file.getBytes(), control, importBook, role);
    }

    @GetMapping(value = "/drafts/{draftId}/tavern/export/worldbook", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<String> exportWorldbook(@PathVariable String draftId) throws Exception {
        draftService.readMeta(draftId);
        String json = tavernImportService.exportWorldbook(draftId);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"tavern-worldbook.json\"")
                .contentType(MediaType.APPLICATION_JSON)
                .body(json);
    }

    @GetMapping(value = "/drafts/{draftId}/characters/{charId}/tavern-card", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<String> exportTavernCard(@PathVariable String draftId, @PathVariable String charId) throws Exception {
        draftService.readMeta(draftId);
        String json = tavernImportService.exportCharacterCard(draftId, charId);
        String safeName = (charId == null ? "character" : charId).replaceAll("[^A-Za-z0-9_-]", "_");
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + safeName + ".tavern-card.json\"")
                .contentType(MediaType.APPLICATION_JSON)
                .body(json);
    }

    // ---- 隔离试玩 ----

    @GetMapping("/preview")
    public Map<String, Object> previewStatus() {
        return previewService.status();
    }

    @PostMapping("/drafts/{draftId}/preview")
    public Map<String, Object> startPreview(@PathVariable String draftId) throws Exception {
        return previewService.startPreview(draftId);
    }

    @PostMapping("/preview/stop")
    public Map<String, Object> stopPreview() throws Exception {
        return previewService.stopPreview();
    }

    // ---- AI Agent 会话 ----

    @GetMapping("/drafts/{draftId}/mentions")
    public List<Map<String, Object>> mentions(@PathVariable String draftId) {
        draftService.readMeta(draftId);
        return mentionService.listOptions(draftId);
    }

    @GetMapping("/drafts/{draftId}/sessions")
    public List<Map<String, Object>> listSessions(@PathVariable String draftId) {
        return agentService.listSessions(draftId);
    }

    @PostMapping("/drafts/{draftId}/sessions")
    public Map<String, Object> createSession(@PathVariable String draftId,
                                             @RequestBody(required = false) Map<String, Object> body) {
        String title = body == null || body.get("title") == null ? "" : String.valueOf(body.get("title"));
        return agentService.createSession(draftId, title);
    }

    @GetMapping("/drafts/{draftId}/sessions/{sessionId}")
    public Map<String, Object> getSession(@PathVariable String draftId, @PathVariable String sessionId) {
        return agentService.getSession(draftId, sessionId);
    }

    @DeleteMapping("/drafts/{draftId}/sessions/{sessionId}")
    public Map<String, Object> deleteSession(@PathVariable String draftId, @PathVariable String sessionId) {
        agentService.deleteSession(draftId, sessionId);
        return Map.of("deleted", true, "sessionId", sessionId);
    }

    @PostMapping("/drafts/{draftId}/sessions/{sessionId}/messages")
    public Map<String, Object> sendMessage(@PathVariable String draftId, @PathVariable String sessionId,
                                           @RequestBody Map<String, Object> body) {
        String message = body == null || body.get("message") == null ? "" : String.valueOf(body.get("message"));
        Object mentions = body == null ? null : body.get("mentions");
        return agentService.sendMessage(draftId, sessionId, message, mentions);
    }

    @PostMapping("/drafts/{draftId}/sessions/{sessionId}/retry")
    public Map<String, Object> retry(@PathVariable String draftId, @PathVariable String sessionId) {
        return agentService.retry(draftId, sessionId);
    }

    @PostMapping("/drafts/{draftId}/sessions/{sessionId}/cancel")
    public Map<String, Object> cancel(@PathVariable String draftId, @PathVariable String sessionId) {
        return agentService.cancel(draftId, sessionId);
    }

    @GetMapping(value = "/drafts/{draftId}/sessions/{sessionId}/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(@PathVariable String draftId, @PathVariable String sessionId) {
        // 先校验会话存在，避免为无效会话挂起连接
        agentService.getSession(draftId, sessionId);
        return eventHub.subscribe(draftId, sessionId);
    }
}
