package com.wanxiang.engine.service.player;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.service.read.ActorReader;
import com.wanxiang.engine.service.store.FileStore;
import com.wanxiang.engine.service.read.ActorView;
import com.wanxiang.engine.service.state.ActorData;
import com.wanxiang.engine.service.scenario.ScenarioRuntimePaths;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 主角卡下拉选项与地区/物品键查询：从 PlayerCardService 抽离的只读装配逻辑。 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PlayerCardOptionsService {

    private final ActorReader actorReader;
    private final ScenarioRuntimePaths runtimePaths;
    private final ObjectMapper om;
    private final FileStore fileStore;
    private final PlayerCardOverrideService playerCardOverrideService;

    public boolean isActiveCustom(SaveState st) {
        if (st == null) return false;
        Map<String, Object> sel = playerCardOverrideService.readPlayerSelection();
        if (sel == null || !"new".equals(str(sel, "mode", ""))) return false;
        String customId = str(sel, "playerId", "");
        return !customId.isBlank() && customId.equals(st.getPlayerId());
    }

    public Map<String, Object> withMode(Map<String, Object> view, SaveState st) {
        Map<String, Object> sel = playerCardOverrideService.readPlayerSelection();
        String customId = sel == null ? "" : str(sel, "playerId", "");
        if (sel != null && "new".equals(str(sel, "mode", "")) && st != null && customId.equals(st.getPlayerId())) {
            view.put("mode", "new");
            view.put("keepOriginalAs", str(sel, "keepOriginalAs", "party"));
            String originalId = str(sel, "originalPlayerId", "");
            view.put("originalPlayerId", originalId);
            ActorView orig = originalId.isBlank() ? null : actorReader.find(originalId).orElse(null);
            view.put("originalName", orig == null ? "" : orig.name());
        } else {
            view.put("mode", "preset");
        }
        return view;
    }

    public Map<String, Object> buildOptions(String selfId) {
        List<Map<String, Object>> actors = new ArrayList<>();
        for (ActorView a : actorReader.allIndividuals()) {
            if (selfId != null && selfId.equals(a.id())) continue;
            ActorData d = a.data();
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", a.id());
            row.put("name", a.name());
            String publicName = d.publicName();
            row.put("publicName", publicName.isBlank() ? a.name() : publicName);
            row.put("role", d.role());
            actors.add(row);
        }
        actors.sort((a, b) -> String.valueOf(a.get("name")).compareToIgnoreCase(String.valueOf(b.get("name"))));
        List<Map<String, Object>> regions = new ArrayList<>();
        for (ActorView a : actorReader.regions()) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", a.id());
            row.put("name", a.name());
            regions.add(row);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("actors", actors);
        out.put("regions", regions);
        out.put("worldItems", worldItemKeys());
        return out;
    }

    public List<String> worldItemKeys() {
        List<String> keys = new ArrayList<>();
        try {
            Path worldFile = runtimePaths.activeScenarioDir().resolve("world/world.json");
            if (!fileStore.isRegularFile(worldFile)) return keys;
            JsonNode docs = om.readTree(fileStore.readString(worldFile)).path("docs").path("items");
            if (docs.isObject()) docs.fieldNames().forEachRemaining(keys::add);
        } catch (Exception e) {
            log.warn("读取世界物品 key 失败：{}", e.getMessage());
        }
        return keys;
    }

    public List<String> regionIds() {
        List<String> ids = new ArrayList<>();
        for (ActorView a : actorReader.regions()) {
            if (a.id() != null) ids.add(a.id());
        }
        return ids;
    }

    private static String str(Map<?, ?> m, String key, String def) {
        Object v = m == null ? null : m.get(key);
        return v == null ? def : String.valueOf(v);
    }
}
