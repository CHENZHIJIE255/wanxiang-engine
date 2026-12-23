package com.wanxiang.engine.service;

import com.wanxiang.engine.entity.ActorKind;
import com.wanxiang.engine.entity.Belief;
import com.wanxiang.engine.entity.Control;
import com.wanxiang.engine.entity.Membership;
import com.wanxiang.engine.entity.SaveState;
import com.wanxiang.engine.entity.TextBlock;
import com.wanxiang.engine.repo.ArcClueRepo;
import com.wanxiang.engine.repo.BeliefRepo;
import com.wanxiang.engine.repo.MembershipRepo;
import com.wanxiang.engine.repo.MemoryRepo;
import com.wanxiang.engine.repo.SaveRepo;
import com.wanxiang.engine.repo.TextBlockRepo;
import com.wanxiang.engine.service.knowledge.KnowledgeService;
import com.wanxiang.engine.service.read.ActorReader;
import com.wanxiang.engine.service.read.ActorView;
import com.wanxiang.engine.service.read.ActorReader;
import com.wanxiang.engine.service.read.ActorView;
import com.wanxiang.engine.service.state.ActorData;
import com.wanxiang.engine.service.state.SaveStateData;
import com.wanxiang.engine.service.turn.TurnPipeline;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 玩家可见的统一图鉴（只返回玩家已知内容，不泄露未发现地区/隐藏派系/秘密文档）：
 * - regions：已到达过的地区及当前地区上级链的公开 commonKnowledge；
 * - factions：主角所属派系，以及在玩家已确立事实/线索/信念/记忆中被提到的派系（仅 commonKnowledge）；
 * - items：当前物品栏物品；若物品带 worldItem 且存在对应 docs.items 文档，附带其说明文本；
 * - people：公开已知/队伍/临时同行者（含公开身份与别名，不含秘密）。
 */
@Service
@RequiredArgsConstructor
public class RegionCodexService {

    private final ActorReader actorReader;
    private final SaveRepo saveRepo;
    private final MembershipRepo membershipRepo;
    private final BeliefRepo beliefRepo;
    private final ArcClueRepo arcClueRepo;
    private final MemoryRepo memoryRepo;
    private final TextBlockRepo textBlockRepo;
    private final ActorLocationService actorLocationService;
    private final KnowledgeService knowledgeService;

    public Map<String, Object> playerCodex() {
        SaveState st = saveRepo.findById(TurnPipeline.SLOT).orElse(null);
        Map<String, Object> out = new LinkedHashMap<>();
        out.putAll(buildRegions(st));
        out.put("factions", buildFactions(st));
        out.put("items", buildItems(st));
        out.put("people", buildPeople(st));
        return out;
    }

    public Map<String, Object> playerRegionCodex() {
        SaveState st = saveRepo.findById(TurnPipeline.SLOT).orElse(null);
        return buildRegions(st);
    }

    private Map<String, Object> buildRegions(SaveState st) {
        List<ActorView> regions = actorReader.regions();
        Map<String, ActorView> byId = RegionHierarchy.byViewId(regions);
        String currentId = st == null || st.getLocationId() == null ? "" : st.getLocationId().trim();

        Set<String> visited = new LinkedHashSet<>();
        if (st != null) {
            for (String id : SaveStateData.of(st).visitedRegions()) {
                if (!id.isBlank()) visited.add(id);
            }
        }
        ActorView current = byId.get(currentId);
        if (current == null && st != null) {
            String loc = SaveStateData.of(st).location();
            current = RegionHierarchy.resolveBestView(regions, loc == null ? "" : loc, currentId);
        }
        if (current != null) visited.addAll(RegionHierarchy.lineageIds(current, byId));

        // 补齐已访问地区的祖先链（兼容旧存档），并过滤已不存在的地区
        Set<String> expanded = new LinkedHashSet<>();
        for (String id : visited) {
            ActorView r = byId.get(id);
            if (r != null) expanded.addAll(RegionHierarchy.lineageIds(r, byId));
        }
        List<String> ids = new ArrayList<>(expanded);
        ids.sort(Comparator
                .comparingInt((String id) -> RegionHierarchy.depth(byId.get(id), byId))
                .thenComparing(id -> {
                    ActorView r = byId.get(id);
                    return r.name() == null ? "" : r.name();
                }));

        List<Map<String, Object>> outRegions = new ArrayList<>();
        for (String id : ids) {
            ActorView r = byId.get(id);
            Map<String, Object> rec = new LinkedHashMap<>();
            rec.put("id", r.id());
            rec.put("name", displayName(r));
            rec.put("parentId", RegionHierarchy.parentId(r));
            rec.put("path", RegionHierarchy.lineageNames(r, byId));
            rec.put("current", r.id().equals(currentId));
            String currency = r.data().currency();
            if (!currency.isEmpty()) rec.put("currency", currency);
            rec.put("commonKnowledge", commonKnowledge(r));
            outRegions.add(rec);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("currentId", currentId);
        out.put("regions", outRegions);
        return out;
    }

    private List<Map<String, Object>> buildFactions(SaveState st) {
        List<ActorView> factions = actorReader.factions();
        if (factions.isEmpty()) return List.of();
        String playerId = st == null || st.getPlayerId() == null ? "" : st.getPlayerId();
        Map<String, String> ownRoles = new LinkedHashMap<>();
        if (!playerId.isBlank()) {
            for (Membership m : membershipRepo.findByActorId(playerId)) {
                if (m.getOrgId() != null && !m.getOrgId().isBlank()) {
                    ownRoles.put(m.getOrgId(), m.getRole() == null ? "" : m.getRole());
                }
            }
        }
        List<String> visibleText = collectVisibleTexts(st, playerId);
        List<Map<String, Object>> out = new ArrayList<>();
        for (ActorView f : factions) {
            String name = displayName(f);
            boolean known = ownRoles.containsKey(f.id());
            if (!known && !name.isBlank()) {
                for (String text : visibleText) {
                    if (text.contains(name)) {
                        known = true;
                        break;
                    }
                }
            }
            if (!known) continue;
            Map<String, Object> rec = new LinkedHashMap<>();
            rec.put("id", f.id());
            rec.put("name", name);
            rec.put("member", ownRoles.containsKey(f.id()));
            if (ownRoles.containsKey(f.id()) && !ownRoles.get(f.id()).isBlank()) {
                rec.put("playerRole", ownRoles.get(f.id()));
            }
            rec.put("commonKnowledge", commonKnowledge(f));
            out.add(rec);
        }
        out.sort(Comparator.comparing(m -> String.valueOf(m.get("name"))));
        return out;
    }

    private List<Map<String, Object>> buildItems(SaveState st) {
        if (st == null) return List.of();
        List<Map<String, Object>> list = SaveStateData.of(st).inventory();
        if (list.isEmpty()) return List.of();
        List<Map<String, Object>> out = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (Map<String, Object> item : list) {
            String name = item.get("name") == null ? "" : String.valueOf(item.get("name")).trim();
            if (name.isEmpty() || !seen.add(name)) continue;
            int count = item.get("count") instanceof Number n ? n.intValue() : 1;
            Map<String, Object> rec = new LinkedHashMap<>();
            rec.put("name", name);
            rec.put("count", count);
            Object widObj = item.get("worldItem");
            String worldItem = widObj == null ? "" : String.valueOf(widObj).trim();
            if (!worldItem.isEmpty()) {
                rec.put("worldItem", worldItem);
                String doc = textBlockRepo.findByOwnerIdAndField("i_" + worldItem, "lore")
                        .map(TextBlock::getContent).orElse("");
                if (!doc.isBlank()) {
                    String text = doc.replaceAll("\\r", "").trim();
                    if (text.length() > 800) text = text.substring(0, 800) + "…";
                    rec.put("description", text);
                }
            }
            out.add(rec);
        }
        return out;
    }

    private List<Map<String, Object>> buildPeople(SaveState st) {
        if (st == null) return List.of();
        SaveStateData stateData = SaveStateData.of(st);
        Set<String> partyIds = new LinkedHashSet<>(stateData.party());
        Map<String, Object> status = stateData.npcStatus();
        String playerId = st.getPlayerId() == null ? "" : st.getPlayerId();
        List<Map<String, Object>> people = new ArrayList<>();
        for (ActorView a : actorReader.allIndividuals()) {
            if (a.kind() != ActorKind.INDIVIDUAL) continue;
            ActorData actorData = a.data();
            boolean known = actorData.known();
            boolean transientActor = actorData.transientActor();
            if (!known && a.control() != Control.PLAYER && !partyIds.contains(a.id()) && !transientActor) continue;
            Map<String, Object> p = new LinkedHashMap<>();
            p.put("name", playerId.isBlank() ? displayName(a) : knowledgeService.displayNameForView(playerId, a));
            String role = actorData.role();
            if (!role.isBlank()) p.put("role", role);
            List<String> aliases = actorData.aliases();
            if (!aliases.isEmpty()) {
                List<String> safeAliases = new ArrayList<>();
                for (String alias : aliases) {
                    String s = alias == null ? "" : alias.trim();
                    if (!s.isEmpty()) safeAliases.add(s);
                }
                if (!safeAliases.isEmpty()) p.put("aliases", safeAliases);
            }
            Object stv = status.get(a.name());
            p.put("status", stv == null ? (a.control() == Control.PLAYER ? "player" : "free") : stv);
            p.put("transient", transientActor);
            p.put("player", a.control() == Control.PLAYER);
            Map<String, Object> regionInfo = actorLocationService.codexRegionView(st, a);
            if (!regionInfo.isEmpty()) {
                p.put("regionId", regionInfo.get("regionId"));
                p.put("regionPath", regionInfo.get("regionPath"));
            }
            people.add(p);
        }
        people.sort(Comparator
                .comparing((Map<String, Object> p) -> Boolean.TRUE.equals(p.get("player")) ? 0 : 1)
                .thenComparing(p -> String.valueOf(p.get("name"))));
        return people;
    }

    /** 玩家已知文本：已确立事实、已解锁线索、主角信念与记忆（用于判断派系是否被提到） */
    private List<String> collectVisibleTexts(SaveState st, String playerId) {
        List<String> texts = new ArrayList<>();
        if (st == null) return texts;
        SaveStateData data = SaveStateData.of(st);
        texts.addAll(data.facts());
        String arcId = data.activeArc();
        if (!arcId.isBlank()) {
            arcClueRepo.findByArcId(arcId).stream().filter(c -> c.isUnlocked()).forEach(c -> {
                if (c.getContent() != null) texts.add(c.getContent());
            });
        }
        if (!playerId.isBlank()) {
            for (Belief b : beliefRepo.findByHolderId(playerId)) {
                if (b.getText() != null) texts.add(b.getText());
            }
            memoryRepo.findByActorIdOrderBySalienceDesc(playerId).forEach(m -> {
                if (m.getNote() != null) texts.add(m.getNote());
            });
        }
        return texts;
    }

    private static String displayName(ActorView a) {
        return a.name() == null || a.name().isBlank() ? a.id() : a.name();
    }

    private static List<String> commonKnowledge(ActorView a) {
        List<String> commonKnowledge = new ArrayList<>();
        for (String raw : a.data().commonKnowledge()) {
            String line = raw == null ? "" : raw.trim();
            if (!line.isEmpty()) commonKnowledge.add(line);
        }
        return commonKnowledge;
    }
}
