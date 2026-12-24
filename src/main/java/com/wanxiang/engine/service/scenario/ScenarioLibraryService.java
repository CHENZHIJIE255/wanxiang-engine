package com.wanxiang.engine.service.scenario;

import com.wanxiang.engine.domain.state.SaveState;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanxiang.engine.scenario.ArcDef;
import com.wanxiang.engine.scenario.ScenarioManifest;
import com.wanxiang.engine.scenario.ScenarioPackage;
import com.wanxiang.engine.service.read.SaveStateReader;
import com.wanxiang.engine.service.read.SaveStateView;
import com.wanxiang.engine.service.store.FileStore;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

/**
 * 剧本门户列表：只读取各剧本 manifest、支线结构和存档摘要，不加载完整剧本文本到内存。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ScenarioLibraryService {

    private final ScenarioRuntimePaths runtimePaths;
    private final ScenarioPackageStore packageStore;
    private final ObjectMapper om;
    private final FileStore fileStore;
    private final SaveStateReader saveStateReader;

    public List<Map<String, Object>> list() {
        LinkedHashSet<String> ids = new LinkedHashSet<>(runtimePaths.listLibraryIds());
        String activeId = runtimePaths.activeScenarioId();
        Path activeDir = runtimePaths.activeScenarioDirOrNull();
        if (activeId != null && activeDir != null && packageStore.isRegularFile(activeDir.resolve("scenario.json"))) {
            ids.add(activeId); // 兼容 wanxiang.scenario-dir 指向剧本库外部的单测/旧配置
        }
        List<Map<String, Object>> out = new ArrayList<>();
        for (String id : ids) out.add(describe(id));
        return out;
    }

    public Map<String, Object> describeActive() {
        String id = runtimePaths.activeScenarioId();
        if (id == null || runtimePaths.activeScenarioDirOrNull() == null) return null;
        return describe(id);
    }

    public Map<String, Object> describe(String id) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("id", id);
        Path dir = resolveDir(id);
        if (dir == null || !packageStore.isRegularFile(dir.resolve("scenario.json"))) {
            item.put("name", id);
            item.put("description", "");
            item.put("playable", false);
            item.put("error", "Missing scenario.json");
            putEmptyStats(item);
            item.put("active", id.equals(runtimePaths.activeScenarioId()));
            item.put("hasSave", false);
            item.put("started", false);
            item.put("save", null);
            return item;
        }
        try {
            ScenarioManifest manifest = ScenarioPackage.readManifest(fileStore, dir, om);
            String name = manifest.getName();
            item.put("name", name == null || name.isBlank() ? id : name);
            item.put("scenarioId", manifest.getScenarioId() == null ? "" : manifest.getScenarioId());
            item.put("version", manifest.getVersion() == null ? "" : manifest.getVersion());
            item.put("description", manifest.getDescription() == null ? "" : manifest.getDescription());
            item.put("playable", true);
        } catch (Exception e) {
            item.put("name", id);
            item.put("description", "");
            item.put("playable", false);
            item.put("error", "Failed to parse scenario.json");
        }
        int[] stats = countStructure(dir);
        item.put("characters", stats[0]);
        item.put("arcs", stats[1]);
        item.put("nodes", stats[2]);
        item.put("endings", stats[3]);

        boolean active = id.equals(runtimePaths.activeScenarioId());
        item.put("active", active);
        Map<String, Object> save = active ? activeSaveSummary() : readSaveMeta(id);
        item.put("hasSave", save != null);
        item.put("started", save != null && isStarted(save));
        item.put("save", save);
        return item;
    }

    private static void putEmptyStats(Map<String, Object> item) {
        item.put("characters", 0);
        item.put("arcs", 0);
        item.put("nodes", 0);
        item.put("endings", 0);
    }

    private Path resolveDir(String id) {
        String activeId = runtimePaths.activeScenarioId();
        Path activeDir = runtimePaths.activeScenarioDirOrNull();
        if (id != null && id.equals(activeId) && activeDir != null) return activeDir;
        if (id == null || !runtimePaths.isValidId(id)) return null;
        return runtimePaths.scenarioDir(id);
    }

    private Map<String, Object> activeSaveSummary() {
        SaveStateView st = saveStateReader.current().orElse(null);
        if (st == null) return null;
        Map<String, Object> save = new LinkedHashMap<>();
        save.put("turnNo", st.turnNo());
        save.put("day", st.day());
        save.put("hour", st.hour());
        save.put("minute", st.minute());
        save.put("ending", st.ending());
        save.put("createdAt", st.updatedAt() == null ? null : st.updatedAt().toString());
        save.put("source", "active");
        return save;
    }

    private Map<String, Object> readSaveMeta(String id) {
        Path meta = runtimePaths.playStateDir(id).resolve("meta.json");
        if (!packageStore.isRegularFile(meta)) return null;
        try {
            Map<?, ?> j = packageStore.readJsonMap(meta);
            Map<String, Object> save = new LinkedHashMap<>();
            save.put("turnNo", num(j.get("turnNo"), 0));
            save.put("day", num(j.get("day"), 1));
            save.put("hour", num(j.get("hour"), 0));
            save.put("minute", num(j.get("minute"), 0));
            save.put("ending", j.get("ending"));
            save.put("createdAt", j.get("createdAt"));
            save.put("source", "bundle");
            return save;
        } catch (Exception e) {
            log.warn("读取剧本存档摘要失败（{}）：{}", id, e.getMessage());
            return null;
        }
    }

    private static int num(Object v, int def) {
        return v instanceof Number n ? n.intValue() : def;
    }

    private static boolean isStarted(Map<String, Object> save) {
        Object turn = save.get("turnNo");
        boolean hasTurn = turn instanceof Number n && n.intValue() > 0;
        return hasTurn || save.get("ending") != null;
    }

    /** 返回 [角色数, 支线数, 节点数, 结局数] */
    private int[] countStructure(Path root) {
        int characters = 0, arcs = 0, nodes = 0, endings = 0;
        Path charsDir = root.resolve("characters");
        if (packageStore.isDirectory(charsDir)) {
            try {
                for (Path d : packageStore.listDirectories(charsDir)) {
                    String name = d.getFileName().toString();
                    if (name.startsWith(".")) continue;
                    if (packageStore.isRegularFile(d.resolve("public.json")) || packageStore.isRegularFile(d.resolve("card.json"))) characters++;
                }
            } catch (Exception ignored) { }
        }
        Path arcsDir = root.resolve("arcs");
        if (packageStore.isDirectory(arcsDir)) {
            try {
                for (Path d : packageStore.listDirectories(arcsDir)) {
                    if (!packageStore.isRegularFile(d.resolve("arc.json"))) continue;
                    arcs++;
                    try {
                        ArcDef arc = ScenarioPackage.readArc(fileStore, d, om);
                        nodes += arc.getNodes() == null ? 0 : arc.getNodes().size();
                        endings += arc.getEndings() == null ? 0 : arc.getEndings().size();
                    } catch (Exception ignored) { }
                }
            } catch (Exception ignored) { }
        }
        return new int[]{characters, arcs, nodes, endings};
    }
}
