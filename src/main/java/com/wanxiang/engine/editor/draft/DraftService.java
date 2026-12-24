package com.wanxiang.engine.editor.draft;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.wanxiang.engine.i18n.ResourceMessages;
import com.wanxiang.engine.scenario.ScenarioManifest;
import com.wanxiang.engine.scenario.ScenarioPackage;
import com.wanxiang.engine.scenario.ValidationResult;
import com.wanxiang.engine.service.LocalLogService;
import com.wanxiang.engine.service.scenario.ScenarioRuntimePaths;
import com.wanxiang.engine.service.scenario.ScenarioValidator;
import com.wanxiang.engine.service.store.FileStore;
import com.wanxiang.engine.service.store.LocalFileStore;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 编辑器草稿存储：位于 <scenariosRoot>/.drafts/<draftId>/。
 * - 只从静态剧本复制，不带存档/运行时 overrides/secrets/audit；
 * - 所有写入走路径沙箱 + 原子写 + revision 快照；
 * - 校验/试玩/发布前必须 error=0；
 * - 发布一律生成不冲突的新剧本 ID，不覆盖任何已有剧本或其运行时存档目录。
 */
@Slf4j
@Service
public class DraftService {

    private static final Set<String> TEXT_EXTS = Set.of(".json", ".jsonl", ".md", ".txt");
    static final long MAX_FILE_BYTES = 2L * 1024 * 1024;

    private final ScenarioRuntimePaths runtimePaths;
    private final ObjectMapper om;
    private final LocalLogService localLog;
    private final FileStore fileStore;

    private final Map<String, Object> locks = new ConcurrentHashMap<>();
    private final DraftReferenceService referenceService;
    private final DraftRevisionService revisionService;
    private final DraftPublishService publishService;
    private final DraftFileService fileService;
    private final DraftScaffoldService scaffoldService;

    @Autowired
    public DraftService(ScenarioRuntimePaths runtimePaths, ObjectMapper om, LocalLogService localLog,
                        DraftReferenceService referenceService, FileStore fileStore) {
        this.runtimePaths = runtimePaths;
        this.om = om;
        this.localLog = localLog;
        this.fileStore = fileStore;
        this.referenceService = referenceService;
        this.revisionService = new DraftRevisionService(this, om, localLog);
        this.publishService = new DraftPublishService(this, runtimePaths, om, localLog);
        this.fileService = new DraftFileService(this, localLog);
        this.scaffoldService = new DraftScaffoldService(this, om, localLog);
    }

    public DraftService(ScenarioRuntimePaths runtimePaths, ObjectMapper om, LocalLogService localLog) {
        this(runtimePaths, om, localLog,
                new DraftReferenceService(runtimePaths, om, localLog, new LocalFileStore()),
                new LocalFileStore());
    }

    public FileStore fileStore() {
        return fileStore;
    }

    // ================= 草稿列表 / CRUD =================

    public List<Map<String, Object>> listDrafts() {
        Path root = runtimePaths.draftsRoot();
        List<Map<String, Object>> out = new ArrayList<>();
        if (!fileStore.isDirectory(root)) return out;
        try {
            for (Path dir : fileStore.list(root)) {
                if (!fileStore.isDirectory(dir)) continue;
                String id = dir.getFileName().toString();
                if (!runtimePaths.isValidId(id)) continue;
                try {
                    DraftMeta meta = readMeta(id);
                    out.add(metaSummary(meta));
                } catch (Exception e) {
                    log.warn("读取草稿元信息失败（{}）：{}", id, e.getMessage());
                }
            }
        } catch (Exception e) {
            log.warn("扫描草稿目录失败：{}", e.getMessage());
        }
        out.sort(Comparator.comparing((Map<String, Object> m) -> String.valueOf(m.getOrDefault("updatedAt", ""))).reversed());
        return out;
    }

    public Map<String, Object> createDraft(Map<String, Object> req) throws Exception {
        Map<String, Object> body = req == null ? Map.of() : req;
        String mode = str(body, "mode", "blank").trim().toLowerCase(Locale.ROOT);
        String draftId = generateDraftId();
        Path dir = runtimePaths.draftDir(draftId);
        synchronized (lockFor(draftId)) {
            fileStore.createDirectories(dir);
            boolean ok = false;
            try {
                String language;
                String name;
                String sourceId = null;
                if ("copy".equals(mode)) {
                    sourceId = str(body, "sourceId", "").trim();
                    if (sourceId.isEmpty()) throw new IllegalArgumentException("sourceId is required when copying a scenario");
                    Path sourceDir = resolveStaticScenario(sourceId);
                    DraftPathUtils.copyVisibleTree(fileStore, sourceDir, dir, false);
                    JsonNode manifest = DraftPathUtils.readOrEmptyObject(om, fileStore, dir.resolve("scenario.json"));
                    if (!(manifest instanceof ObjectNode mo)) throw new IllegalArgumentException("Source scenario.json is not a JSON object");
                    String reqName = str(body, "name", "").trim();
                    if (!reqName.isEmpty()) mo.put("name", reqName);
                    String reqLang = normalizeLanguage(str(body, "language", ""), "");
                    if (!reqLang.isEmpty()) mo.put("language", reqLang);
                    if (!mo.hasNonNull("schemaVersion")) mo.put("schemaVersion", 1);
                    DraftPathUtils.atomicWrite(fileStore, dir.resolve("scenario.json"), om.writerWithDefaultPrettyPrinter().writeValueAsString(mo) + "\n");
                    language = normalizeLanguage(str(body, "language", ""), mo.path("language").asText("zh-CN"));
                    name = mo.path("name").asText("").trim();
                    if (name.isEmpty()) name = sourceId;
                } else {
                    language = normalizeLanguage(str(body, "language", ""), "zh-CN");
                    name = str(body, "name", "").trim();
                    if (name.isEmpty()) name = ResourceMessages.get("common", language, "scenario.untitled");
                    writeBlankSkeleton(dir, draftId, name, language);
                    sourceId = null;
                }
                String now = Instant.now().toString();
                DraftMeta meta = new DraftMeta();
                meta.setDraftId(draftId);
                meta.setName(name);
                meta.setSourceScenarioId(sourceId);
                meta.setLanguage(language);
                meta.setDescription("");
                meta.setRevision(0);
                meta.setCreatedAt(now);
                meta.setUpdatedAt(now);
                saveMeta(draftId, meta);
                revisionService.snapshotDraft(draftId, 0, "create draft", "system");
                ok = true;
                localLog.activity("editor", "create_draft", ctx("draftId", draftId, "mode", mode, "sourceId", sourceId, "language", language));
                return getDraft(draftId);
            } finally {
                if (!ok) DraftPathUtils.deleteTree(fileStore, dir);
            }
        }
    }

    public Map<String, Object> getDraft(String draftId) {
        synchronized (lockFor(draftId)) {
            DraftMeta meta = readMeta(draftId);
            Map<String, Object> out = new LinkedHashMap<>(metaSummary(meta));
            out.put("files", listFiles(draftId));
            out.put("references", listReferences(draftId));
            return out;
        }
    }

    public void deleteDraft(String draftId) {
        synchronized (lockFor(draftId)) {
            Path dir = requireDraftDir(draftId);
            DraftPathUtils.deleteTree(fileStore, dir);
            locks.remove(draftId);
            localLog.activity("editor", "delete_draft", ctx("draftId", draftId));
        }
    }

    /** 草稿目录的绝对路径（要求草稿存在） */
    public Path draftDirPath(String draftId) {
        return requireDraftDir(draftId);
    }

    public DraftMeta readMeta(String draftId) {
        Path dir = requireDraftDir(draftId);
        Path file = dir.resolve(".draft.json");
        if (!fileStore.isRegularFile(file)) throw new IllegalArgumentException("Draft not found: " + draftId);
        try {
            DraftMeta meta = om.readValue(fileStore.readString(file), DraftMeta.class);
            if (meta.getFormatVersion() > DraftMeta.CURRENT_FORMAT_VERSION) {
                throw new IllegalArgumentException("Unsupported draft formatVersion " + meta.getFormatVersion()
                        + " (max supported: " + DraftMeta.CURRENT_FORMAT_VERSION + ")");
            }
            if (meta.getFormatVersion() < DraftMeta.CURRENT_FORMAT_VERSION) meta.setFormatVersion(DraftMeta.CURRENT_FORMAT_VERSION);
            if (meta.getDraftId() == null || meta.getDraftId().isBlank()) meta.setDraftId(draftId);
            if (meta.getLanguage() == null || meta.getLanguage().isBlank()) meta.setLanguage("zh-CN");
            return meta;
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("Failed to read draft metadata: " + e.getMessage(), e);
        }
    }

    // ================= 文件读写 =================

    // ================= 文件操作 / 脚手架（委派 DraftFileService / DraftScaffoldService） =================

    public List<Map<String, Object>> listFiles(String draftId) {
        return fileService.listFiles(draftId);
    }

    public Map<String, Object> readFile(String draftId, String relativePath) {
        return fileService.readFile(draftId, relativePath);
    }

    public Map<String, Object> writeFile(String draftId, String relativePath, String content, String summary, String author) throws Exception {
        return fileService.writeFile(draftId, relativePath, content, summary, author);
    }

    public Map<String, Object> writeFiles(String draftId, Map<String, String> fileContents, String summary, String author) throws Exception {
        return fileService.writeFiles(draftId, fileContents, summary, author);
    }

    public Map<String, Object> scaffold(String draftId, Map<String, Object> req) throws Exception {
        return scaffoldService.scaffold(draftId, req);
    }

    public Map<String, Object> patchFile(String draftId, String relativePath, String oldText, String newText,
                                         boolean replaceAll, String author) throws Exception {
        return fileService.patchFile(draftId, relativePath, oldText, newText, replaceAll, author);
    }

    public Map<String, Object> deleteFile(String draftId, String relativePath, String author) throws Exception {
        return fileService.deleteFile(draftId, relativePath, author);
    }

    public Map<String, Object> renameFile(String draftId, String fromPath, String toPath, String author) throws Exception {
        return fileService.renameFile(draftId, fromPath, toPath, author);
    }

    public Map<String, Object> deleteFiles(String draftId, List<String> paths, String author) throws Exception {
        return fileService.deleteFiles(draftId, paths, author);
    }

    public Map<String, Object> revertFile(String draftId, String relativePath, int revision, String author) throws Exception {
        return fileService.revertFile(draftId, relativePath, revision, author);
    }

    // ================= 校验 / 发布 =================

    public ValidationResult validate(String draftId) {
        synchronized (lockFor(draftId)) {
            DraftMeta meta = readMeta(draftId);
            ValidationResult result = ScenarioValidator.validateDetailed(fileStore, draftDir(draftId), om);
            Map<String, Object> summary = new LinkedHashMap<>();
            summary.put("valid", result.isValid());
            summary.put("errorCount", result.getErrorCount());
            summary.put("warningCount", result.getWarningCount());
            summary.put("checkedAt", Instant.now().toString());
            meta.setLastValidation(summary);
            try {
                saveMeta(draftId, meta);
            } catch (Exception e) {
                log.warn("保存草稿校验摘要失败：{}", e.getMessage());
            }
            return result;
        }
    }

    // ================= 发布 / 修订（委派 DraftPublishService / DraftRevisionService） =================

    public Map<String, Object> publish(String draftId, Map<String, Object> req) throws Exception {
        return publishService.publish(draftId, req);
    }

    public Map<String, Object> listRevisions(String draftId) {
        return revisionService.listRevisions(draftId);
    }

    public Map<String, Object> restoreRevision(String draftId, int revision) throws Exception {
        return revisionService.restoreRevision(draftId, revision);
    }

    public Map<String, Object> revisionDiff(String draftId, int revision) {
        return revisionService.revisionDiff(draftId, revision);
    }

    public Map<String, Object> revisionRangeDiff(String draftId, int fromRevision, int toRevision) {
        return revisionService.revisionRangeDiff(draftId, fromRevision, toRevision);
    }

    // ================= 参考资料（.refs，不随发布/导出） =================

    public List<Map<String, Object>> listReferences(String draftId) { return referenceService.listReferences(draftId); }

    public Map<String, Object> addReference(String draftId, String originalName, byte[] bytes) throws Exception {
        return referenceService.addReference(draftId, originalName, bytes);
    }

    public Map<String, Object> readReference(String draftId, String nameOrId) {
        return referenceService.readReference(draftId, nameOrId);
    }

    public boolean deleteReference(String draftId, String nameOrId) throws Exception {
        return referenceService.deleteReference(draftId, nameOrId);
    }

    public String searchReferences(String draftId, String query) {
        return referenceService.searchReferences(draftId, query);
    }

    // ================= 给 Agent 的摘要 =================

    public String fileTreeSummary(String draftId) {
        List<Map<String, Object>> files = listFiles(draftId);
        StringBuilder sb = new StringBuilder();
        int limit = Math.min(files.size(), 200);
        for (int i = 0; i < limit; i++) {
            Map<String, Object> f = files.get(i);
            sb.append("- ").append(f.get("path")).append(" (").append(f.get("size")).append(" bytes)\n");
        }
        if (files.size() > limit) sb.append("… ").append(files.size() - limit).append(" more files\n");
        return sb.toString();
    }

    public String referencesSummary(String draftId) {
        List<Map<String, Object>> refs = listReferences(draftId);
        if (refs.isEmpty()) return "(none)";
        StringBuilder sb = new StringBuilder();
        int limit = Math.min(refs.size(), 50);
        for (int i = 0; i < limit; i++) {
            Map<String, Object> r = refs.get(i);
            sb.append("- ").append(r.get("name")).append(" (").append(r.get("size")).append(" bytes)\n");
        }
        if (refs.size() > limit) sb.append("… ").append(refs.size() - limit).append(" more\n");
        return sb.toString();
    }

    // ================= 内部工具 =================

    private void writeBlankSkeleton(Path dir, String draftId, String name, String language) throws Exception {
        fileStore.createDirectories(dir.resolve("world"));
        fileStore.createDirectories(dir.resolve("world/regions"));
        fileStore.createDirectories(dir.resolve("characters/c_hero"));
        fileStore.createDirectories(dir.resolve("arcs/a_main"));
        ObjectNode manifest = om.createObjectNode();
        manifest.put("schemaVersion", 1);
        manifest.put("language", language);
        manifest.put("name", name);
        manifest.put("version", "0.1.0");
        manifest.put("description", "");
        manifest.put("playerId", "c_hero");
        manifest.put("startArc", "a_main");
        manifest.putArray("party");
        ObjectNode entry = manifest.putObject("entry");
        entry.put("day", 1);
        entry.put("hour", 8);
        entry.put("minute", 0);
        entry.put("location", "r_start");
        DraftPathUtils.atomicWrite(fileStore, dir.resolve("scenario.json"), om.writerWithDefaultPrettyPrinter().writeValueAsString(manifest) + "\n");

        ObjectNode region = om.createObjectNode();
        region.put("id", "r_start");
        region.put("name", ResourceMessages.get("editor", language, "draft.skeleton.region_name"));
        DraftPathUtils.atomicWrite(fileStore, dir.resolve("world/regions/r_start.json"),
                om.writerWithDefaultPrettyPrinter().writeValueAsString(region) + "\n");
        ObjectNode world = om.createObjectNode();
        world.putArray("facts");
        ObjectNode docs = world.putObject("docs");
        docs.put("world", "world/overview.md");
        DraftPathUtils.atomicWrite(fileStore, dir.resolve("world/world.json"), om.writerWithDefaultPrettyPrinter().writeValueAsString(world) + "\n");
        DraftPathUtils.atomicWrite(fileStore, dir.resolve("world/overview.md"),
                ResourceMessages.get("editor", language, "scaffold.world_overview"));

        ObjectNode pub = om.createObjectNode();
        String playerName = ResourceMessages.get("editor", language, "draft.skeleton.player_name");
        pub.put("id", "c_hero");
        pub.put("name", playerName);
        pub.put("publicName", playerName);
        pub.put("kind", "INDIVIDUAL");
        pub.put("control", "PLAYER");
        pub.putArray("templates");
        ObjectNode pd = pub.putObject("data");
        pd.put("role", ResourceMessages.get("editor", language, "draft.skeleton.player_role"));
        pd.putArray("aliases");
        pd.put("known", true);
        DraftPathUtils.atomicWrite(fileStore, dir.resolve("characters/c_hero/public.json"), om.writerWithDefaultPrettyPrinter().writeValueAsString(pub) + "\n");

        ObjectNode sec = om.createObjectNode();
        sec.put("id", "c_hero");
        sec.put("trueName", playerName);
        sec.put("trueIdentity", ResourceMessages.get("editor", language, "draft.skeleton.player_identity"));
        ObjectNode sd = sec.putObject("data");
        sd.put("persona", "");
        sd.put("examples", "");
        sd.putArray("secrets");
        ObjectNode stats = sd.putObject("stats");
        stats.put("hp", 100);
        stats.put("stability", 100);
        sd.putArray("items");
        sd.putArray("abilities");
        ObjectNode motives = sd.putObject("motives");
        ObjectNode cur = motives.putObject("current");
        cur.put("text", "");
        cur.put("weight", 50);
        sd.putArray("constraints");
        ObjectNode agenda = sd.putObject("agenda");
        agenda.put("title", "");
        agenda.put("hoursPerStep", 1);
        agenda.putArray("steps");
        sec.putArray("beliefs");
        DraftPathUtils.atomicWrite(fileStore, dir.resolve("characters/c_hero/secret.json"), om.writerWithDefaultPrettyPrinter().writeValueAsString(sec) + "\n");
        DraftPathUtils.atomicWrite(fileStore, dir.resolve("characters/c_hero/relations.jsonl"), "");

        ObjectNode arc = om.createObjectNode();
        arc.put("id", "a_main");
        arc.put("kind", "MAIN");
        arc.put("title", ResourceMessages.get("editor", language, "draft.skeleton.arc_title"));
        arc.put("status", "ACTIVE");
        arc.put("windowFromHour", 0);
        arc.put("windowToHour", 48);
        ObjectNode node = arc.putArray("nodes").addObject();
        node.put("id", "n1");
        node.put("ord", 1);
        node.put("scene", ResourceMessages.get("editor", language, "scaffold.arc_default_scene"));
        var opts = node.putArray("options");
        opts.addObject().put("kind", "talk").put("text", ResourceMessages.get("editor", language, "scaffold.arc_option_talk"));
        opts.addObject().put("kind", "investigate").put("text", ResourceMessages.get("editor", language, "scaffold.arc_option_investigate"));
        opts.addObject().put("kind", "push").put("text", ResourceMessages.get("editor", language, "scaffold.arc_option_push"));
        opts.addObject().put("kind", "risk").put("text", ResourceMessages.get("editor", language, "scaffold.arc_option_risk"));
        node.put("goal", ResourceMessages.get("editor", language, "scaffold.arc_goal"));
        node.putArray("advanceAnyFlags").add("main_progress");
        node.putArray("advanceOnLocation");
        node.putArray("advanceAnyKeywords");
        arc.putArray("endings");
        arc.putArray("clues");
        arc.putArray("threats");
        DraftPathUtils.atomicWrite(fileStore, dir.resolve("arcs/a_main/arc.json"), om.writerWithDefaultPrettyPrinter().writeValueAsString(arc) + "\n");
        DraftPathUtils.atomicWrite(fileStore, dir.resolve("arcs/a_main/cause.md"), "");
        DraftPathUtils.atomicWrite(fileStore, dir.resolve("arcs/a_main/truth.md"), "");
    }

    private Path resolveStaticScenario(String sourceId) {
        if (!runtimePaths.isValidId(sourceId)) throw new IllegalArgumentException("Invalid scenario ID: " + sourceId);
        Path lib = runtimePaths.scenarioDir(sourceId);
        if (fileStore.isRegularFile(lib.resolve("scenario.json"))) return lib;
        if (sourceId.equals(runtimePaths.activeScenarioId())) {
            Path active = runtimePaths.activeScenarioDirOrNull();
            if (active != null && fileStore.isRegularFile(active.resolve("scenario.json"))) return active;
        }
        throw new IllegalArgumentException("Scenario does not exist: " + sourceId);
    }

    Path requireDraftDir(String draftId) {
        Path dir = runtimePaths.draftDir(draftId);
        if (!fileStore.isDirectory(dir)) throw new IllegalArgumentException("Draft not found: " + draftId);
        return dir;
    }

    Path draftDir(String draftId) {
        return runtimePaths.draftDir(draftId);
    }

    Object lockFor(String draftId) {
        return locks.computeIfAbsent(draftId, k -> new Object());
    }

    void forgetDraftLock(String draftId) {
        locks.remove(draftId);
    }

    void snapshotDraft(String draftId, int revision, String summary, String author) throws Exception {
        revisionService.snapshotDraft(draftId, revision, summary, author);
    }

    void saveMeta(String draftId, DraftMeta meta) throws Exception {
        Path dir = draftDir(draftId);
        fileStore.createDirectories(dir);
        meta.setFormatVersion(DraftMeta.CURRENT_FORMAT_VERSION);
        DraftPathUtils.atomicWrite(fileStore, dir.resolve(".draft.json"), om.writerWithDefaultPrettyPrinter().writeValueAsString(meta) + "\n");
    }

    private Map<String, Object> metaSummary(DraftMeta meta) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("draftId", meta.getDraftId());
        out.put("name", meta.getName() == null ? "" : meta.getName());
        out.put("sourceScenarioId", meta.getSourceScenarioId());
        out.put("language", meta.getLanguage());
        out.put("description", meta.getDescription() == null ? "" : meta.getDescription());
        out.put("revision", meta.getRevision());
        out.put("createdAt", meta.getCreatedAt());
        out.put("updatedAt", meta.getUpdatedAt());
        out.put("lastValidation", meta.getLastValidation() == null ? Map.of() : meta.getLastValidation());
        return out;
    }

    void syncMetaFromManifest(DraftMeta meta) {
        try {
            Path manifestFile = draftDir(meta.getDraftId()).resolve("scenario.json");
            if (!fileStore.isRegularFile(manifestFile)) return;
            ScenarioManifest manifest = ScenarioPackage.readManifest(fileStore, draftDir(meta.getDraftId()), om);
            if (manifest.getName() != null && !manifest.getName().isBlank()) meta.setName(manifest.getName());
            if (manifest.getLanguage() != null && !manifest.getLanguage().isBlank()) meta.setLanguage(manifest.getLanguage());
            if (manifest.getDescription() != null) meta.setDescription(manifest.getDescription());
        } catch (Exception ignored) {
            // scenario.json 编辑中途可能是半截 JSON，草稿允许宽松保存
        }
    }

    private static String generateDraftId() {
        String time = Long.toString(System.currentTimeMillis(), 36);
        String rand = UUID.randomUUID().toString().replace("-", "").substring(0, 4);
        return "d_" + time + "_" + rand;
    }

    static String normalizeLanguage(String candidate, String fallback) {
        String c = candidate == null ? "" : candidate.trim();
        if (List.of("zh-CN", "en").contains(c)) return c;
        String f = fallback == null ? "" : fallback.trim();
        return List.of("zh-CN", "en").contains(f) ? f : "zh-CN";
    }

    static int countOccurrences(String text, String needle) {
        int count = 0;
        int idx = 0;
        while ((idx = text.indexOf(needle, idx)) >= 0) {
            count++;
            idx += needle.length();
        }
        return count;
    }

    static int num(Object v, int def) {
        return v instanceof Number n ? n.intValue() : def;
    }

    static boolean boolVal(Object v) {
        if (v instanceof Boolean b) return b;
        return v != null && ("true".equalsIgnoreCase(String.valueOf(v).trim()) || "1".equals(String.valueOf(v).trim()));
    }

    static String str(Map<String, Object> body, String key, String def) {
        Object v = body == null ? null : body.get(key);
        return v == null ? def : String.valueOf(v);
    }

    static Map<String, Object> ctx(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) {
            if (kv[i] != null && kv[i + 1] != null) m.put(String.valueOf(kv[i]), kv[i + 1]);
        }
        return m;
    }
}
