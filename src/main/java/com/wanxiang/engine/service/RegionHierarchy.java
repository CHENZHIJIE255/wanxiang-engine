package com.wanxiang.engine.service;

import com.wanxiang.engine.entity.Actor;
import com.wanxiang.engine.entity.SaveState;
import com.wanxiang.engine.service.read.ActorView;
import com.wanxiang.engine.service.state.SaveStateData;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 地区层级辅助：
 * - 地区数据（Actor kind=REGION）的 data.parentId 指向父地区 id；
 * - 位置文本匹配优先选择层级更深、名称更长的地区（例如 location="德国·柏林" 时优先命中 柏林 而非 德国）；
 * - 地区 lore 组装与 advanceOnLocation 匹配会沿父链向上查找。
 */
public final class RegionHierarchy {

    private RegionHierarchy() {}

    public static Map<String, Actor> byId(List<Actor> regions) {
        Map<String, Actor> map = new LinkedHashMap<>();
        if (regions == null) return map;
        for (Actor r : regions) {
            if (r == null || r.getId() == null || r.getId().isBlank()) continue;
            map.put(r.getId(), r);
        }
        return map;
    }

    public static String parentId(Actor region) {
        if (region == null || region.getData() == null) return "";
        Object v = region.getData().get("parentId");
        return v == null ? "" : String.valueOf(v).trim();
    }

    /** 根到当前地区的链路（包含当前地区；自动防护循环引用） */
    public static List<Actor> lineageRootToLeaf(Actor region, Map<String, Actor> byId) {
        List<Actor> out = new ArrayList<>();
        if (region == null) return out;
        Set<String> seen = new HashSet<>();
        Actor cur = region;
        while (cur != null && cur.getId() != null && seen.add(cur.getId())) {
            out.add(0, cur);
            String pid = parentId(cur);
            if (pid.isBlank() || byId == null) break;
            Actor parent = byId.get(pid);
            if (parent == null || parent == cur) break;
            cur = parent;
        }
        return out;
    }

    public static int depth(Actor region, Map<String, Actor> byId) {
        List<Actor> chain = lineageRootToLeaf(region, byId);
        return Math.max(0, chain.size() - 1);
    }

    /** 根到当前地区的名称列表（根在前，当前地区在最后） */
    public static List<String> lineageNames(Actor region, Map<String, Actor> byId) {
        List<String> names = new ArrayList<>();
        for (Actor a : lineageRootToLeaf(region, byId)) {
            String n = a.getName() == null ? "" : a.getName().trim();
            names.add(n.isEmpty() ? String.valueOf(a.getId()) : n);
        }
        return names;
    }

    /** 当前地区及全部祖先地区的 id（含自身） */
    public static Set<String> lineageIds(Actor region, Map<String, Actor> byId) {
        Set<String> ids = new LinkedHashSet<>();
        for (Actor a : lineageRootToLeaf(region, byId)) {
            if (a != null && a.getId() != null && !a.getId().isBlank()) ids.add(a.getId());
        }
        return ids;
    }

    /** 根到当前地区的名称路径（用 › 分隔）；单层地区返回空串，不需要向玩家展示层级 */
    public static String lineagePathLabel(Actor region, Map<String, Actor> byId) {
        List<String> names = lineageNames(region, byId);
        return names.size() <= 1 ? "" : String.join(" › ", names);
    }

    /**
     * 根据地点文本/当前地区 id 选中最具体的地区：
     * 1) 文本精确等于地区 id；
     * 2) 文本包含多个地区名称时，层级更深者优先，其次名称更长者；
     * 3) 文本没有命中任何名称时，退回 currentLocationId 对应地区。
     */
    public static Actor resolveBest(List<Actor> regions, String locText, String currentLocationId) {
        if (regions == null || regions.isEmpty()) return null;
        Map<String, Actor> map = byId(regions);
        String text = locText == null ? "" : locText.trim();
        String curId = currentLocationId == null ? "" : currentLocationId.trim();
        if (!text.isEmpty()) {
            Actor exact = map.get(text);
            if (exact != null) return exact;
        }
        List<Actor> candidates = new ArrayList<>();
        if (!text.isEmpty()) {
            for (Actor r : regions) {
                if (r == null) continue;
                String name = r.getName() == null ? "" : r.getName().trim();
                if (!name.isEmpty() && text.contains(name)) candidates.add(r);
            }
        }
        if (candidates.isEmpty()) {
            if (!curId.isEmpty() && map.containsKey(curId)) return map.get(curId);
            return null;
        }
        candidates.sort(Comparator
                .comparingInt((Actor r) -> depth(r, map)).reversed()
                .thenComparing(Comparator.comparingInt((Actor r) -> (r.getName() == null ? "" : r.getName().trim()).length()).reversed()));
        return candidates.get(0);
    }

    /**
     * advanceOnLocation 匹配：当前地点文本/当前地区 id 命中，或当前所在地区是 token 对应地区的子孙
     * （例如人在“柏林·米特区”时也满足“柏林/德国”的地点推进条件）。
     */
    public static boolean locationMatches(SaveState st, String token, List<Actor> regions) {
        String tok = token == null ? "" : token.trim();
        if (tok.isEmpty()) return false;
        String loc = st.getData() != null && st.getData().get("location") != null
                ? String.valueOf(st.getData().get("location")) : "";
        if (!loc.isBlank() && loc.contains(tok)) return true;
        String locId = st.getLocationId() == null ? "" : st.getLocationId().trim();
        if (tok.equals(locId)) return true;
        Map<String, Actor> map = byId(regions);
        Actor current = map.get(locId);
        if (current == null) current = resolveBest(regions, loc, locId);
        if (current == null) return false;
        for (Actor r : lineageRootToLeaf(current, map)) {
            if (tok.equals(r.getId()) || tok.equals(r.getName() == null ? "" : r.getName().trim())) return true;
        }
        return false;
    }

    // ================= ActorView 只读路径重载 =================

    public static Map<String, ActorView> byViewId(List<ActorView> regions) {
        Map<String, ActorView> map = new LinkedHashMap<>();
        if (regions == null) return map;
        for (ActorView r : regions) {
            if (r == null || r.id() == null || r.id().isBlank()) continue;
            map.put(r.id(), r);
        }
        return map;
    }

    public static String parentId(ActorView region) {
        return region == null ? "" : region.data().parentId();
    }

    public static List<ActorView> lineageRootToLeaf(ActorView region, Map<String, ActorView> byId) {
        List<ActorView> out = new ArrayList<>();
        if (region == null) return out;
        Set<String> seen = new HashSet<>();
        ActorView cur = region;
        while (cur != null && cur.id() != null && seen.add(cur.id())) {
            out.add(0, cur);
            String pid = parentId(cur);
            if (pid.isBlank() || byId == null) break;
            ActorView parent = byId.get(pid);
            if (parent == null || parent == cur) break;
            cur = parent;
        }
        return out;
    }

    public static int depth(ActorView region, Map<String, ActorView> byId) {
        return Math.max(0, lineageRootToLeaf(region, byId).size() - 1);
    }

    public static List<String> lineageNames(ActorView region, Map<String, ActorView> byId) {
        List<String> names = new ArrayList<>();
        for (ActorView a : lineageRootToLeaf(region, byId)) {
            String n = a.name() == null ? "" : a.name().trim();
            names.add(n.isEmpty() ? String.valueOf(a.id()) : n);
        }
        return names;
    }

    public static Set<String> lineageIds(ActorView region, Map<String, ActorView> byId) {
        Set<String> ids = new LinkedHashSet<>();
        for (ActorView a : lineageRootToLeaf(region, byId)) {
            if (a != null && a.id() != null && !a.id().isBlank()) ids.add(a.id());
        }
        return ids;
    }

    public static String lineagePathLabel(ActorView region, Map<String, ActorView> byId) {
        List<String> names = lineageNames(region, byId);
        return names.size() <= 1 ? "" : String.join(" › ", names);
    }

    public static ActorView resolveBestView(List<ActorView> regions, String locText, String currentLocationId) {
        if (regions == null || regions.isEmpty()) return null;
        Map<String, ActorView> map = byViewId(regions);
        String text = locText == null ? "" : locText.trim();
        String curId = currentLocationId == null ? "" : currentLocationId.trim();
        if (!text.isEmpty()) {
            ActorView exact = map.get(text);
            if (exact != null) return exact;
        }
        List<ActorView> candidates = new ArrayList<>();
        if (!text.isEmpty()) {
            for (ActorView r : regions) {
                if (r == null) continue;
                String name = r.name() == null ? "" : r.name().trim();
                if (!name.isEmpty() && text.contains(name)) candidates.add(r);
            }
        }
        if (candidates.isEmpty()) {
            if (!curId.isEmpty() && map.containsKey(curId)) return map.get(curId);
            return null;
        }
        candidates.sort(Comparator
                .comparingInt((ActorView r) -> depth(r, map)).reversed()
                .thenComparing(Comparator.comparingInt((ActorView r) -> (r.name() == null ? "" : r.name().trim()).length()).reversed()));
        return candidates.get(0);
    }


    public static boolean locationMatchesView(SaveState st, String token, List<ActorView> regions) {
        String tok = token == null ? "" : token.trim();
        if (tok.isEmpty()) return false;
        String loc = st == null ? null : SaveStateData.of(st).location();
        if (loc == null) loc = "";
        if (!loc.isBlank() && loc.contains(tok)) return true;
        String locId = st == null || st.getLocationId() == null ? "" : st.getLocationId().trim();
        if (tok.equals(locId)) return true;
        Map<String, ActorView> map = byViewId(regions);
        ActorView current = map.get(locId);
        if (current == null) current = resolveBestView(regions, loc, locId);
        if (current == null) return false;
        for (ActorView r : lineageRootToLeaf(current, map)) {
            String name = r.name() == null ? "" : r.name().trim();
            if (tok.equals(r.id()) || tok.equals(name)) return true;
        }
        return false;
    }

}
