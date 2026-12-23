package com.wanxiang.engine.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.wanxiang.engine.entity.Actor;
import com.wanxiang.engine.entity.ActorKind;
import com.wanxiang.engine.entity.Control;
import com.wanxiang.engine.entity.SaveState;
import com.wanxiang.engine.service.read.ActorReader;
import com.wanxiang.engine.service.read.ActorView;
import com.wanxiang.engine.service.state.SaveStateData;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 角色所在地区：
 * - 角色卡 public.data.regionId（公开地区）/ secret.data.regionId（GM 真相地区）；
 * - 运行时 SaveState.data.actorLocations：{actorId: {regionId, location, updatedTurn}}，由 deltas.actor_locations 更新；
 * - 优先级：运行时 actorLocations > secretInfo.regionId > publicInfo.regionId > 顶层 data.regionId（旧格式/通用）；
 * - 不修改静态角色文件，reset / 回滚由存档快照控制。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ActorLocationService {

    public static final String KEY = "actorLocations";

    private final ActorReader actorReader;

    public Map<String, Object> runtimeMap(SaveState st) {
        if (st == null) return new LinkedHashMap<>();
        return SaveStateData.of(st).actorLocations();
    }

    /** 静态角色卡的地区 id（secret 优先，可选 public） */
    public String staticRegionId(Actor a, boolean preferSecret) {
        if (a == null || a.getData() == null || a.getData().isEmpty()) return "";
        if (preferSecret) {
            String sec = infoField(a, "secretInfo", "regionId");
            if (!sec.isBlank()) return sec;
        }
        String pub = infoField(a, "publicInfo", "regionId");
        if (!pub.isBlank()) return pub;
        Object top = a.getData().get("regionId");
        return top == null ? "" : String.valueOf(top).trim();
    }

    private String infoField(Actor a, String infoKey, String field) {
        if (a == null || a.getData() == null) return "";
        Object info = a.getData().get(infoKey);
        if (!(info instanceof Map<?, ?> m)) return "";
        Object v = m.get(field);
        return v == null ? "" : String.valueOf(v).trim();
    }

    /** 引擎有效地区（运行时 > GM 真相 > 公开地区） */
    public String effectiveRegionId(SaveState st, Actor a) {
        if (a == null) return "";
        if (st != null) {
            Map<String, Object> map = SaveStateData.of(st).actorLocations();
            if (map.get(a.getId()) instanceof Map<?, ?> m) {
                Object rid = m.get("regionId");
                if (rid != null && !String.valueOf(rid).isBlank()) return String.valueOf(rid).trim();
            }
        }
        String sec = infoField(a, "secretInfo", "regionId");
        if (!sec.isBlank()) return sec;
        String pub = infoField(a, "publicInfo", "regionId");
        if (!pub.isBlank()) return pub;
        Object top = a.getData() == null ? null : a.getData().get("regionId");
        return top == null ? "" : String.valueOf(top).trim();
    }

    /** 引擎有效地区（ActorView 读路径版本）：运行时 > GM 真相 > 公开地区 > 顶层 regionId */
    public String effectiveRegionIdView(SaveState st, ActorView a) {
        if (a == null) return "";
        if (st != null) {
            Map<String, Object> map = SaveStateData.of(st).actorLocations();
            if (map.get(a.id()) instanceof Map<?, ?> m) {
                Object rid = m.get("regionId");
                if (rid != null && !String.valueOf(rid).isBlank()) return String.valueOf(rid).trim();
            }
        }
        Object sec = a.data().secretInfo().get("regionId");
        if (sec != null && !String.valueOf(sec).isBlank()) return String.valueOf(sec).trim();
        Object pub = a.data().publicInfo().get("regionId");
        if (pub != null && !String.valueOf(pub).isBlank()) return String.valueOf(pub).trim();
        return a.data().regionId();
    }

    /** 玩家图鉴可见的公开地区（主角用当前位置；其他角色只用公开地区/已知运行时位置） */
    public Map<String, Object> codexRegion(SaveState st, Actor a) {
        if (a == null || st == null) return Map.of();
        String rid;
        if (a.getControl() == Control.PLAYER) {
            rid = currentPlayerRegionId(st);
        } else {
            // 玩家图鉴只展示公开地区（publicInfo.regionId）或已公开的运行时位置；不泄露 secret 隐藏地区
            rid = infoField(a, "publicInfo", "regionId");
            if (rid.isBlank()) {
                SaveStateData stateData = SaveStateData.of(st);
                boolean known = Boolean.TRUE.equals(a.getData() == null ? null : a.getData().get("known"));
                boolean party = stateData.party().contains(a.getId());
                if (known || party) {
                    Map<String, Object> locs = stateData.actorLocations();
                    if (locs.get(a.getId()) instanceof Map<?, ?> em) {
                        Object v = em.get("regionId");
                        if (v != null) rid = String.valueOf(v).trim();
                    }
                }
            }
        }
        if (rid.isBlank()) return Map.of();
        List<String> path = regionPath(st, rid);
        if (path.isEmpty()) return Map.of();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("regionId", rid);
        out.put("regionPath", path);
        return out;
    }

    /** 玩家图鉴公开地区（ActorView 读路径版本） */
    public Map<String, Object> codexRegionView(SaveState st, ActorView a) {
        if (a == null || st == null) return Map.of();
        String rid;
        if (a.control() == Control.PLAYER) {
            rid = currentPlayerRegionId(st);
        } else {
            Object pub = a.data().publicInfo().get("regionId");
            rid = pub == null ? "" : String.valueOf(pub).trim();
            if (rid.isBlank()) {
                SaveStateData stateData = SaveStateData.of(st);
                boolean known = a.data().known();
                boolean party = stateData.party().contains(a.id());
                if (known || party) {
                    Object locs = stateData.actorLocations().get(a.id());
                    if (locs instanceof Map<?, ?> em) {
                        Object v = em.get("regionId");
                        if (v != null) rid = String.valueOf(v).trim();
                    }
                }
            }
        }
        if (rid.isBlank()) return Map.of();
        List<String> path = regionPath(st, rid);
        if (path.isEmpty()) return Map.of();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("regionId", rid);
        out.put("regionPath", path);
        return out;
    }

    public List<String> regionPath(SaveState st, String regionId) {
        if (regionId == null || regionId.isBlank()) return List.of();
        List<ActorView> regions = actorReader.regions();
        Map<String, ActorView> map = RegionHierarchy.byViewId(regions);
        ActorView region = map.get(regionId.trim());
        if (region == null) return List.of();
        return RegionHierarchy.lineageNames(region, map);
    }

    /** 主角当前所在地区 id（按当前地点文本/地区 id 解析） */
    public String currentPlayerRegionId(SaveState st) {
        if (st == null) return "";
        List<ActorView> regions = actorReader.regions();
        String locText = SaveStateData.of(st).location();
        if (locText == null) locText = "";
        ActorView cur = RegionHierarchy.resolveBestView(regions, locText, st.getLocationId());
        return cur == null ? "" : cur.id();
    }

    /** 应用事实层/审校层的 deltas.actor_locations：{角色: {"regionId":"r_x","location":"具体地点"}} */
    public void applyUpdates(SaveState st, JsonNode updates) {
        if (st == null || updates == null || !updates.isObject() || updates.isEmpty()) return;
        SaveStateData stateData = SaveStateData.of(st);
        Map<String, Object> map = new LinkedHashMap<>(stateData.actorLocations());
        List<ActorView> regions = actorReader.regions();
        int turn = stateData.turnNo() + 1;
        updates.fields().forEachRemaining(e -> {
            ActorView a = actorReader.find(e.getKey()).orElse(null);
            if (a == null || a.kind() != ActorKind.INDIVIDUAL) {
                log.warn("忽略未知角色的 actor_locations：{}", e.getKey());
                return;
            }
            JsonNode v = e.getValue();
            String regionRaw = "";
            String loc = "";
            if (v != null && v.isTextual()) {
                loc = v.asText("").trim();
                regionRaw = loc;
            } else if (v != null && v.isObject()) {
                regionRaw = v.path("regionId").asText("").trim();
                if (regionRaw.isBlank()) regionRaw = v.path("region").asText("").trim();
                loc = v.path("location").asText("").trim();
            }
            if (regionRaw.isBlank() && loc.isBlank()) return;
            Map<String, Object> entry = new LinkedHashMap<>();
            if (map.get(a.id()) instanceof Map<?, ?> old) {
                for (Map.Entry<?, ?> oe : old.entrySet()) {
                    if (oe.getKey() != null) entry.put(String.valueOf(oe.getKey()), oe.getValue());
                }
            }
            String resolved = resolveRegionIdView(regions, regionRaw);
            if (!regionRaw.isBlank() && resolved.isBlank()) {
                log.warn("忽略未知地区 actor_locations：{} -> {}", a.name(), regionRaw);
            } else if (!resolved.isBlank()) {
                entry.put("regionId", resolved);
            }
            if (!loc.isBlank()) entry.put("location", loc.length() > 120 ? loc.substring(0, 120) : loc);
            entry.put("updatedTurn", turn);
            map.put(a.id(), entry);
        });
        stateData.actorLocations(map);
    }

    private String resolveRegionIdView(List<ActorView> regions, String raw) {
        if (raw == null || raw.isBlank()) return "";
        String t = raw.trim();
        if (regions == null || regions.isEmpty()) return "";
        Map<String, ActorView> map = RegionHierarchy.byViewId(regions);
        if (map.containsKey(t)) return t;
        for (ActorView r : regions) {
            if (r == null) continue;
            String name = r.name() == null ? "" : r.name().trim();
            if (!name.isBlank() && name.equals(t)) return r.id();
        }
        ActorView best = RegionHierarchy.resolveBestView(regions, t, "");
        return best == null ? "" : best.id();
    }

    /** 给事实层 GM 的【角色所在地区】结构化上下文 */
    public String contextBlock(SaveState st) {
        if (st == null) return "";
        List<ActorView> all = new ArrayList<>(actorReader.allIndividuals());
        all.sort(Comparator.comparing(a -> a.name() == null ? "" : a.name()));
        List<ActorView> regions = actorReader.regions();
        Map<String, ActorView> byId = RegionHierarchy.byViewId(regions);
        Map<String, Object> locations = SaveStateData.of(st).actorLocations();
        StringBuilder sb = new StringBuilder();
        for (ActorView a : all) {
            if (a.kind() != ActorKind.INDIVIDUAL || a.control() == Control.PLAYER) continue;
            String rid = effectiveRegionIdView(st, a);
            if (rid.isBlank()) continue;
            ActorView region = byId.get(rid);
            if (region == null) continue;
            List<String> path = RegionHierarchy.lineageNames(region, byId);
            if (path.isEmpty()) continue;
            if (sb.length() == 0) {
                sb.append("【角色所在地区（引擎结构化状态：场景中角色必须与其所在地区一致；移动角色用 deltas.actor_locations）】\n");
            }
            sb.append("- ").append(a.name()).append("：").append(String.join(" › ", path));
            if (locations.get(a.id()) instanceof Map<?, ?> m) {
                Object loc = m.get("location");
                if (loc != null && !String.valueOf(loc).isBlank()) sb.append("（").append(String.valueOf(loc).trim()).append("）");
            }
            sb.append("\n");
        }
        return sb.toString();
    }
}
