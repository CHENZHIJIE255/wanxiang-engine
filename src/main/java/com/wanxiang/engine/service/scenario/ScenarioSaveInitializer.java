package com.wanxiang.engine.service.scenario;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.scenario.CharacterDef;
import com.wanxiang.engine.scenario.ScenarioManifest;
import com.wanxiang.engine.scenario.ScenarioPackage;
import com.wanxiang.engine.scenario.WorldDef;
import com.wanxiang.engine.service.state.SaveStateData;
import com.wanxiang.engine.service.state.SaveStateSchema;
import com.wanxiang.engine.service.store.SaveStateStore;
import com.wanxiang.engine.service.turn.TurnPipeline;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

/** 初始存档创建与静态同步时保留运行时的存档清单字段（场景键/队伍/入口/锚点/初始物品与信念）。 */
@Slf4j
@Service
@RequiredArgsConstructor
class ScenarioSaveInitializer {

    private final ObjectMapper om;
    private final SaveStateStore saveStateStore;

    void createInitialSave(ScenarioPackage pkg) {
        ScenarioManifest manifest = pkg.getManifest();
        WorldDef world = pkg.getWorld();
        ScenarioManifest.Entry entry = manifest.getEntry() == null ? new ScenarioManifest.Entry() : manifest.getEntry();
        String entryLocation = nz(entry.getLocation()).trim();
        if (entryLocation.isBlank()) throw new IllegalStateException("scenario.json is missing entry.location");
        Map<String, Object> data = new HashMap<>();
        data.put(SaveStateSchema.VERSION_KEY, SaveStateSchema.CURRENT_VERSION);
        data.put("activeArc", nz(manifest.getStartArc()));
        data.put("nodeOrd", 0);
        data.put("turnNo", 0);
        data.put("flags", new LinkedHashMap<String, Object>());
        List<Map<String, Object>> initialItems = buildInitialInventory(pkg.getCharacters(), manifest.getPlayerId());
        data.put("inventory", copyInventoryList(initialItems));
        data.put("initialInventory", copyInventoryList(initialItems));
        data.put("anchors", om.convertValue(world.getAnchors() == null ? List.of() : world.getAnchors(), List.class));
        data.put("anchorsFired", new ArrayList<>());
        Map<String, Object> entryMap = new LinkedHashMap<>();
        entryMap.put("day", entry.getDay());
        entryMap.put("hour", entry.getHour());
        entryMap.put("minute", entry.getMinute());
        entryMap.put("location", entryLocation);
        data.put("entry", entryMap);
        data.put("visitedRegions", initialVisitedRegions(world, entryLocation));
        data.put("party", manifest.getParty() == null ? new ArrayList<>() : new ArrayList<>(manifest.getParty()));
        data.put("scenarioName", nz(manifest.getName()));
        data.put("scenarioKey", pkg.getRoot().getFileName() == null ? "" : pkg.getRoot().getFileName().toString());
        data.put("initialBeliefs", buildInitialBeliefs(pkg.getCharacters()));
        data.put("eventReactions", om.convertValue(world.getReactions() == null ? List.of() : world.getReactions(), List.class));
        SaveState st = SaveState.builder().slot(TurnPipeline.SLOT)
                .day(entry.getDay()).hour(entry.getHour()).minute(entry.getMinute())
                .locationId(entryLocation).playerId(nz(manifest.getPlayerId())).chapter("ch1")
                .data(data)
                .build();
        SaveStateSchema.normalize(st);
        saveStateStore.save(st);
    }

    /** 初始已探索地区：开局地点 + 其全部上级地区（用于玩家地区图鉴与地区分级展示） */
    private List<String> initialVisitedRegions(WorldDef world, String locationId) {
        Map<String, WorldDef.RegionDef> byId = new LinkedHashMap<>();
        if (world != null && world.getRegions() != null) {
            for (WorldDef.RegionDef r : world.getRegions()) {
                if (r != null && r.getId() != null && !r.getId().isBlank()) byId.put(r.getId().trim(), r);
            }
        }
        LinkedHashSet<String> out = new LinkedHashSet<>();
        String cur = locationId == null ? "" : locationId.trim();
        int guard = 0;
        while (!cur.isEmpty() && byId.containsKey(cur) && out.add(cur) && guard++ < 64) {
            String pid = byId.get(cur).getParentId();
            cur = pid == null ? "" : pid.trim();
        }
        return new ArrayList<>(out);
    }

    void syncSaveManifest(ScenarioPackage pkg) {
        SaveState st = saveStateStore.find(TurnPipeline.SLOT).orElse(null);
        if (st == null) return;
        ScenarioManifest manifest = pkg.getManifest();
        WorldDef world = pkg.getWorld();
        boolean changed = SaveStateSchema.normalize(st);
        SaveStateData stateData = SaveStateData.of(st);
        String dirKey = pkg.getRoot().getFileName() == null ? "" : pkg.getRoot().getFileName().toString();
        if (!dirKey.isBlank() && !dirKey.equals(stateData.scenarioKey())) {
            stateData.scenarioKey(dirKey);
            changed = true;
        }
        if (manifest.getParty() != null) {
            List<String> party = new ArrayList<>(manifest.getParty());
            List<String> oldParty = stateData.hasParty() ? stateData.party() : null;
            if (!party.equals(oldParty)) {
                stateData.party(party);
                changed = true;
            }
        }
        if (notBlank(manifest.getName()) && !manifest.getName().equals(stateData.scenarioName())) {
            stateData.scenarioName(manifest.getName());
            changed = true;
        }
        ScenarioManifest.Entry entry = manifest.getEntry();
        if (entry != null && notBlank(entry.getLocation())) {
            Map<String, Object> newEntry = new LinkedHashMap<>();
            newEntry.put("day", entry.getDay());
            newEntry.put("hour", entry.getHour());
            newEntry.put("minute", entry.getMinute());
            newEntry.put("location", entry.getLocation());
            if (!newEntry.equals(stateData.entry())) {
                stateData.entry(newEntry);
                changed = true;
            }
        }
        List<?> anchors = om.convertValue(world.getAnchors() == null ? List.of() : world.getAnchors(), List.class);
        if (!anchors.equals(stateData.anchors())) {
            stateData.anchors(anchors);
            changed = true;
        }
        List<?> reactions = om.convertValue(world.getReactions() == null ? List.of() : world.getReactions(), List.class);
        if (!reactions.equals(stateData.eventReactions())) {
            stateData.eventReactions(reactions);
            changed = true;
        }
        if (!stateData.hasInitialInventory()) {
            List<Map<String, Object>> initialItems = buildInitialInventory(pkg.getCharacters(), manifest.getPlayerId());
            if (!initialItems.isEmpty()) {
                stateData.initialInventory(copyInventoryList(initialItems));
                changed = true;
            }
        }
        List<Map<String, Object>> beliefs = buildInitialBeliefs(pkg.getCharacters());
        List<Map<String, Object>> oldInitialBeliefs = stateData.hasInitialBeliefs() ? stateData.initialBeliefs() : null;
        if (!beliefs.equals(oldInitialBeliefs)) {
            stateData.initialBeliefs(beliefs);
            changed = true;
            if (oldInitialBeliefs != null) {
                // 明确策略：已有存档的当前运行时信念表保持不动（可能已被剧情改变）；重置/重开时使用新的 initialBeliefs
                log.info("静态同步：已更新 initialBeliefs 初始信念快照；当前运行时信念保持不变（重开/重置后生效）");
            }
        }
        if (changed) saveStateStore.save(st);
    }

    /** 主角 secret.json 中的 items（含可堆叠的货币类物品，如 现金 count=320）作为开局物品栏与重置基线 */
    private List<Map<String, Object>> buildInitialInventory(List<ScenarioPackage.CharacterEntry> characters, String playerId) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (characters == null || playerId == null || playerId.isBlank()) return out;
        String pid = playerId.trim();
        for (ScenarioPackage.CharacterEntry entry : characters) {
            String id = trim(entry.getPublicFile().getId());
            if (!pid.equals(id)) continue;
            CharacterDef.SecretData secData = entry.getSecretFile().getData();
            if (secData == null || secData.getItems() == null) continue;
            for (CharacterDef.ItemDef item : secData.getItems()) {
                if (item == null) continue;
                String name = trim(item.getName());
                if (name.isEmpty()) continue;
                int count = item.getCount() == null ? 1 : item.getCount();
                if (count <= 0) continue;
                Map<String, Object> existing = out.stream().filter(m -> name.equals(String.valueOf(m.get("name")))).findFirst().orElse(null);
                if (existing != null) {
                    existing.put("count", ((Number) existing.get("count")).intValue() + count);
                } else {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("name", name);
                    row.put("count", count);
                    String worldItem = trim(item.getWorldItem());
                    if (!worldItem.isEmpty()) row.put("worldItem", worldItem);
                    out.add(row);
                }
            }
            break;
        }
        return out;
    }

    private static List<Map<String, Object>> copyInventoryList(List<Map<String, Object>> src) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> m : src) {
            Map<String, Object> copy = new LinkedHashMap<>();
            m.forEach((k, v) -> copy.put(String.valueOf(k), v));
            out.add(copy);
        }
        return out;
    }

    private List<Map<String, Object>> buildInitialBeliefs(List<ScenarioPackage.CharacterEntry> characters) {
        List<Map<String, Object>> list = new ArrayList<>();
        if (characters == null) return list;
        for (ScenarioPackage.CharacterEntry entry : characters) {
            String holderId = trim(entry.getPublicFile().getId());
            if (holderId.isEmpty()) continue;
            List<CharacterDef.BeliefDef> beliefs = entry.getSecretFile().getBeliefs();
            if (beliefs == null) continue;
            for (CharacterDef.BeliefDef b : beliefs) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("holderId", holderId);
                m.put("text", nz(b.getText()));
                m.put("layer", b.getLayer() == null || b.getLayer() == CharacterDef.BeliefLayer.INVALID ? "CURRENT" : b.getLayer().name());
                m.put("certainty", b.getCertainty());
                m.put("truthValue", b.getTruthValue() == null || b.getTruthValue() == CharacterDef.TruthValue.INVALID ? "UNKNOWN" : b.getTruthValue().name());
                if (notBlank(b.getSource())) m.put("source", b.getSource());
                if (b.getFalsifiable() != null) m.put("falsifiable", b.getFalsifiable());
                list.add(m);
            }
        }
        return list;
    }

    private static String trim(String s) {
        return s == null ? "" : s.trim();
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }

    private static boolean notBlank(String s) {
        return s != null && !s.isBlank();
    }

    private static String defaultIfBlank(String s, String def) {
        return s == null || s.isBlank() ? def : s;
    }
}
