package com.wanxiang.engine.service.scenario;

import com.wanxiang.engine.service.store.FileStore;
import com.wanxiang.engine.service.store.LocalFileStore;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Pattern;

/**
 * 多剧本运行时路径解析：
 * - 剧本库根目录（默认 scenarios/）；
 * - 活动剧本标记（<runtimeRoot>/.active），记录门户最后打开的剧本；
 * - 每个剧本独立的运行时目录：
 *   <runtimeRoot>/<scenarioId>/{secrets,audit,snapshots,saves/current}。
 *
 * 保留 wanxiang.secrets.dir / wanxiang.audit.dir / wanxiang.snapshots.dir 覆盖项，便于旧配置和单测使用；
 * 生产环境不设置这些覆盖项时，自动按活动剧本隔离。
 */
@Slf4j
@Service
public class ScenarioRuntimePaths {

    private static final Pattern SAFE_ID = Pattern.compile("^[A-Za-z0-9][A-Za-z0-9._-]{0,79}$");
    private static final String MARKER_FILE = ".active";

    private final Path scenariosRoot;
    private final Path runtimeRoot;
    private final Path legacyScenarioDir;
    private final Path legacySecretsDir;
    private final Path legacyAuditDir;
    private final Path legacySnapshotsDir;
    private final FileStore fileStore;

    private volatile String activeId;
    private volatile Path activeDir;

    public ScenarioRuntimePaths(
            String scenariosDir,
            String scenarioDir,
            String runtimeDir,
            String secretsDir,
            String auditDir,
            String snapshotsDir) {
        this(scenariosDir, scenarioDir, runtimeDir, secretsDir, auditDir, snapshotsDir, new LocalFileStore());
    }

    @Autowired
    public ScenarioRuntimePaths(
            @Value("${wanxiang.scenarios-dir:scenarios}") String scenariosDir,
            @Value("${wanxiang.scenario-dir:}") String scenarioDir,
            @Value("${wanxiang.runtime-dir:}") String runtimeDir,
            @Value("${wanxiang.secrets.dir:}") String secretsDir,
            @Value("${wanxiang.audit.dir:}") String auditDir,
            @Value("${wanxiang.snapshots.dir:}") String snapshotsDir,
            FileStore fileStore) {
        this.fileStore = fileStore == null ? new LocalFileStore() : fileStore;
        this.scenariosRoot = Path.of(blankTo(scenariosDir, "scenarios")).toAbsolutePath().normalize();
        this.legacyScenarioDir = blank(scenarioDir) ? null : Path.of(scenarioDir).toAbsolutePath().normalize();
        this.legacySecretsDir = blank(secretsDir) ? null : Path.of(secretsDir).toAbsolutePath().normalize();
        this.legacyAuditDir = blank(auditDir) ? null : Path.of(auditDir).toAbsolutePath().normalize();
        this.legacySnapshotsDir = blank(snapshotsDir) ? null : Path.of(snapshotsDir).toAbsolutePath().normalize();
        if (!blank(runtimeDir)) {
            this.runtimeRoot = Path.of(runtimeDir).toAbsolutePath().normalize();
        } else if (legacySecretsDir != null) {
            // 旧测试/单剧本配置只指定了 secrets/audit/snapshots 目录：把活动标记放在它们共同的父目录
            this.runtimeRoot = legacySecretsDir.getParent() == null ? Path.of("data/scenarios").toAbsolutePath().normalize()
                    : legacySecretsDir.getParent();
        } else {
            this.runtimeRoot = Path.of("data/scenarios").toAbsolutePath().normalize();
        }
    }

    public Path scenariosRoot() {
        return scenariosRoot;
    }

    public Path runtimeRoot() {
        return runtimeRoot;
    }

    public Path activeMarker() {
        return runtimeRoot.resolve(MARKER_FILE);
    }

    public String activeScenarioId() {
        return activeId;
    }

    public Path activeScenarioDir() {
        Path dir = activeDir;
        if (dir == null) throw new IllegalStateException("No active scenario selected; open a scenario from the portal first");
        return dir;
    }

    /** 当前活动剧本的显示目录名（用于日志/元信息） */
    public String activeScenarioDirName() {
        Path dir = activeScenarioDir();
        Path name = dir.getFileName();
        return name == null ? dir.toString() : name.toString();
    }

    public Path activeScenarioDirOrNull() {
        return activeDir;
    }

    /** 更新当前活动剧本并持久化标记 */
    public void setActive(String id, Path scenarioDir) {
        String safeId = requireSafeId(id);
        Path abs = scenarioDir.toAbsolutePath().normalize();
        synchronized (this) {
            this.activeId = safeId;
            this.activeDir = abs;
            try {
                fileStore.createDirectories(runtimeRoot);
                fileStore.writeStringAtomic(activeMarker(), safeId + "\n");
            } catch (Exception e) {
                log.warn("写入活动剧本标记失败：{}", e.getMessage());
            }
        }
        log.info("活动剧本已切换为：{}（{}）", safeId, abs);
    }

    public String readMarker() {
        try {
            Path marker = activeMarker();
            if (!fileStore.isRegularFile(marker)) return null;
            String id = fileStore.readString(marker).trim();
            return id.isEmpty() ? null : id;
        } catch (Exception e) {
            return null;
        }
    }

    public boolean isValidId(String id) {
        return id != null && SAFE_ID.matcher(id).matches() && !id.contains("..");
    }

    public String requireSafeId(String id) {
        if (!isValidId(id)) throw new IllegalArgumentException("Invalid scenario ID: " + id);
        return id;
    }

    /** 剧本库中的标准剧本目录：<scenariosRoot>/<id> */
    public Path scenarioDir(String id) {
        String safeId = requireSafeId(id);
        Path dir = scenariosRoot.resolve(safeId).normalize();
        if (!dir.startsWith(scenariosRoot)) throw new IllegalArgumentException("Scenario path escapes the library root: " + id);
        return dir;
    }

    /** 解析活动剧本目录：优先剧本库目录；若不存在则允许旧的 wanxiang.scenario-dir 外部目录（单测/兼容） */
    public Path resolveActiveScenarioDir(String id) {
        if (!isValidId(id)) return null;
        Path lib = scenarioDir(id);
        if (fileStore.isRegularFile(lib.resolve("scenario.json"))) return lib;
        String legacyId = legacyScenarioId();
        if (legacyScenarioDir != null && id.equals(legacyId) && fileStore.isRegularFile(legacyScenarioDir.resolve("scenario.json"))) {
            return legacyScenarioDir;
        }
        return null;
    }

    public Path legacyScenarioDir() {
        return legacyScenarioDir;
    }

    /** 旧配置 wanxiang.scenario-dir 对应的剧本 ID（若目录存在） */
    public String legacyScenarioId() {
        if (legacyScenarioDir == null || !fileStore.isDirectory(legacyScenarioDir)) return null;
        if (!fileStore.isRegularFile(legacyScenarioDir.resolve("scenario.json"))) return null;
        Path fileName = legacyScenarioDir.getFileName();
        if (fileName != null) {
            String name = fileName.toString();
            if (isValidId(name)) return name;
        }
        return sanitizeId(legacyScenarioDir.getFileName() == null ? "scenario" : legacyScenarioDir.getFileName().toString());
    }

    /** 列出剧本库中带 scenario.json 的剧本目录名（不含隐藏/临时目录） */
    public List<String> listLibraryIds() {
        if (!fileStore.isDirectory(scenariosRoot)) return List.of();
        List<String> ids = new ArrayList<>();
        try {
            for (Path p : fileStore.list(scenariosRoot)) {
                if (!fileStore.isDirectory(p)) continue;
                String name = p.getFileName().toString();
                if (!isValidId(name)) continue;
                if (!fileStore.isRegularFile(p.resolve("scenario.json"))) continue;
                ids.add(name);
            }
        } catch (Exception e) {
            log.warn("扫描剧本库失败：{}", e.getMessage());
        }
        ids.sort(Comparator.naturalOrder());
        return ids;
    }

    public Path perScenarioDir(String id) {
        String safeId = requireSafeId(id);
        Path dir = runtimeRoot.resolve(safeId).normalize();
        if (!dir.startsWith(runtimeRoot)) throw new IllegalArgumentException("Runtime path escapes the runtime root: " + id);
        return dir;
    }

    public Path secretsDir(String id) {
        return perScenarioDir(id).resolve("secrets");
    }

    public Path auditDir(String id) {
        return perScenarioDir(id).resolve("audit");
    }

    public Path snapshotsDir(String id) {
        return perScenarioDir(id).resolve("snapshots");
    }

    public Path playStateDir(String id) {
        return perScenarioDir(id).resolve("saves").resolve("current");
    }

    public Path overridesDir(String id) {
        return perScenarioDir(id).resolve("overrides");
    }

    /** 剧本草稿根目录：<scenariosRoot>/.drafts（隐藏目录，不进入剧本库列表/导出） */
    public Path draftsRoot() {
        return scenariosRoot.resolve(".drafts");
    }

    public Path draftDir(String draftId) {
        String safe = requireSafeId(draftId);
        Path dir = draftsRoot().resolve(safe).normalize();
        if (!dir.startsWith(draftsRoot())) throw new IllegalArgumentException("Draft path escapes the drafts root: " + draftId);
        return dir;
    }

    public Path draftReferencesDir(String draftId) {
        return draftDir(draftId).resolve(".refs");
    }

    /** 编辑器试玩使用的隔离运行时 ID（不与任何正式剧本 ID 冲突） */
    public static String previewRuntimeId(String draftId) {
        String safe = sanitizeId(draftId);
        String id = "preview_" + safe;
        return id.length() > 80 ? id.substring(0, 80) : id;
    }

    public boolean isPreviewRuntimeId(String id) {
        return id != null && id.startsWith("preview_");
    }

    public Path previewOriginMarker() {
        return runtimeRoot.resolve(".preview-origin.json");
    }

    public Path overridesDir() {
        return overridesDir(requireActiveId());
    }

    // ---- 当前活动剧本的运行时目录（旧覆盖项优先，否则按剧本隔离）----

    public Path secretsDir() {
        return legacySecretsDir != null ? legacySecretsDir : secretsDir(requireActiveId());
    }

    public Path auditDir() {
        return legacyAuditDir != null ? legacyAuditDir : auditDir(requireActiveId());
    }

    public Path snapshotsDir() {
        return legacySnapshotsDir != null ? legacySnapshotsDir : snapshotsDir(requireActiveId());
    }

    public Path playStateDir() {
        return playStateDir(requireActiveId());
    }

    public boolean usesLegacyOverrides() {
        return legacySecretsDir != null || legacyAuditDir != null || legacySnapshotsDir != null;
    }

    public boolean isDefaultRuntimeLayout() {
        return runtimeRoot.equals(Path.of("data/scenarios").toAbsolutePath().normalize());
    }

    private String requireActiveId() {
        String id = activeId;
        if (id == null) throw new IllegalStateException("No active scenario selected; open a scenario from the portal first");
        return id;
    }

    public static String sanitizeId(String raw) {
        String s = raw == null ? "" : raw.trim().replaceAll("[^A-Za-z0-9._-]+", "_");
        s = s.replaceAll("^\\.+", "").replaceAll("_+", "_").replaceAll("^_+|_+$", "");
        if (s.length() > 72) s = s.substring(0, 72);
        if (s.isBlank()) s = "scenario";
        if (!s.matches("^[A-Za-z0-9].*")) s = "s_" + s;
        return SAFE_ID.matcher(s).matches() ? s : "scenario";
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }

    private static String blankTo(String s, String def) {
        return blank(s) ? def : s;
    }
}
