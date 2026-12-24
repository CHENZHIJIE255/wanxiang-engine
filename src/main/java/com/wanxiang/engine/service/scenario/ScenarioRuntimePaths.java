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
 */
@Slf4j
@Service
public class ScenarioRuntimePaths {

    private static final Pattern SAFE_ID = Pattern.compile("^[A-Za-z0-9][A-Za-z0-9._-]{0,79}$");
    private static final String MARKER_FILE = ".active";

    private final Path scenariosRoot;
    private final Path runtimeRoot;
    private final FileStore fileStore;

    private volatile String activeId;
    private volatile Path activeDir;

    public ScenarioRuntimePaths(String scenariosDir, String runtimeDir) {
        this(scenariosDir, runtimeDir, new LocalFileStore());
    }

    @Autowired
    public ScenarioRuntimePaths(
            @Value("${wanxiang.scenarios-dir:scenarios}") String scenariosDir,
            @Value("${wanxiang.runtime-dir:}") String runtimeDir,
            FileStore fileStore) {
        this.fileStore = fileStore == null ? new LocalFileStore() : fileStore;
        this.scenariosRoot = Path.of(blankTo(scenariosDir, "scenarios")).toAbsolutePath().normalize();
        this.runtimeRoot = blank(runtimeDir)
                ? Path.of("data/scenarios").toAbsolutePath().normalize()
                : Path.of(runtimeDir).toAbsolutePath().normalize();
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

    /** 解析剧本库中的剧本目录：目录存在且包含 scenario.json 才有效 */
    public Path resolveActiveScenarioDir(String id) {
        if (!isValidId(id)) return null;
        Path lib = scenarioDir(id);
        return fileStore.isRegularFile(lib.resolve("scenario.json")) ? lib : null;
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

    // ---- 当前活动剧本的运行时目录（按剧本隔离）----

    public Path secretsDir() {
        return secretsDir(requireActiveId());
    }

    public Path auditDir() {
        return auditDir(requireActiveId());
    }

    public Path snapshotsDir() {
        return snapshotsDir(requireActiveId());
    }

    public Path playStateDir() {
        return playStateDir(requireActiveId());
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
