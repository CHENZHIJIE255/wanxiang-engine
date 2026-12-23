package com.wanxiang.engine.service.player;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanxiang.engine.entity.Actor;
import com.wanxiang.engine.entity.ActorKind;
import com.wanxiang.engine.entity.SaveState;
import com.wanxiang.engine.repo.ActorRepo;
import com.wanxiang.engine.service.scenario.ScenarioRuntimePaths;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.nio.file.Files;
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

    private final ActorRepo actorRepo;
    private final ScenarioRuntimePaths runtimePaths;
    private final ObjectMapper om;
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
            Actor orig = originalId.isBlank() ? null : actorRepo.findById(originalId).orElse(null);
            view.put("originalName", orig == null ? "" : orig.getName());
        } else {
            view.put("mode", "preset");
        }
        return view;
    }

    public Map<String, Object> buildOptions(String selfId) {
        List<Map<String, Object>> actors = new ArrayList<>();
        for (Actor a : actorRepo.findAll()) {
            if (a.getKind() != ActorKind.INDIVIDUAL) continue;
            if (selfId != null && selfId.equals(a.getId())) continue;
            Map<String, Object> d = a.getData() == null ? Map.of() : a.getData();
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", a.getId());
            row.put("name", a.getName());
            row.put("publicName", str(d, "publicName", a.getName()));
            row.put("role", str(d, "role", ""));
            actors.add(row);
        }
        actors.sort((a, b) -> String.valueOf(a.get("name")).compareToIgnoreCase(String.valueOf(b.get("name"))));
        List<Map<String, Object>> regions = new ArrayList<>();
        for (Actor a : actorRepo.findAll()) {
            if (a.getKind() != ActorKind.REGION) continue;
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", a.getId());
            row.put("name", a.getName());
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
            if (!Files.isRegularFile(worldFile)) return keys;
            JsonNode docs = om.readTree(worldFile.toFile()).path("docs").path("items");
            if (docs.isObject()) docs.fieldNames().forEachRemaining(keys::add);
        } catch (Exception e) {
            log.warn("读取世界物品 key 失败：{}", e.getMessage());
        }
        return keys;
    }

    public List<String> regionIds() {
        List<String> ids = new ArrayList<>();
        for (Actor a : actorRepo.findAll()) {
            if (a.getKind() == ActorKind.REGION && a.getId() != null) ids.add(a.getId());
        }
        return ids;
    }

    private static String str(Map<?, ?> m, String key, String def) {
        Object v = m == null ? null : m.get(key);
        return v == null ? def : String.valueOf(v);
    }
}
