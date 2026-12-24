package com.wanxiang.engine.service.context;

import com.wanxiang.engine.domain.actor.Actor;

import com.wanxiang.engine.domain.state.SaveState;

import com.fasterxml.jackson.databind.JsonNode;
import com.wanxiang.engine.domain.shared.*;
import com.wanxiang.engine.domain.content.WorldFact;
import com.wanxiang.engine.domain.arc.Arc;
import com.wanxiang.engine.domain.arc.ArcNode;
import com.wanxiang.engine.service.store.ArcStore;
import com.wanxiang.engine.service.store.ScenarioContentStore;
import com.wanxiang.engine.service.FactTextPolicy;
import com.wanxiang.engine.service.NpcStatusService;
import com.wanxiang.engine.service.RegionHierarchy;
import com.wanxiang.engine.service.StateData;
import com.wanxiang.engine.service.TransientActorService;
import com.wanxiang.engine.service.knowledge.KnowledgeService;
import com.wanxiang.engine.service.prompt.PromptLabels;
import com.wanxiang.engine.service.read.ActorReader;
import com.wanxiang.engine.service.read.ActorView;
import com.wanxiang.engine.service.state.ActorData;
import com.wanxiang.engine.service.state.ArcData;
import com.wanxiang.engine.service.state.SaveStateData;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** ContextBuilder 共享区块：玩家卡、队伍、敌方/意图、知识边界、锁定事实与地区设定。 */
@Service
@RequiredArgsConstructor
public class ContextBlockBuilder {

    private final ArcStore arcStore;
    private final ScenarioContentStore contentStore;
    private final ActorReader actorReader;
    private final KnowledgeService knowledgeService;
    private final NpcStatusService npcStatusService;
    private final TransientActorService transientActorService;

    /** 过滤已过期的“正在/尚未/待定”类临时状态，只保留长期有效的设定 */
    List<String> activeDynamicFacts(List<?> raw) {
        List<String> out = new java.util.ArrayList<>();
        for (Object o : raw) {
            if (o == null) continue;
            String s = String.valueOf(o);
            if (!FactTextPolicy.isEphemeralFact(s)) out.add(s);
        }
        return out;
    }
    /** 按当前地点文本匹配地区设定（如“兰茨贝格·监狱外土路”→ 兰茨贝格地区），避免 locationId 停留在入口地区 */
    java.util.Optional<String> resolveLocationLore(SaveState st, String locText) {
        List<ActorView> regions = actorReader.regions();
        ActorView best = RegionHierarchy.resolveBestView(regions, locText,
                st.getLocationId() == null ? "" : String.valueOf(st.getLocationId()));
        if (best == null) return java.util.Optional.empty();
        Map<String, ActorView> byId = RegionHierarchy.byViewId(regions);
        List<ActorView> lineage = RegionHierarchy.lineageRootToLeaf(best, byId);
        StringBuilder sb = new StringBuilder();
        String currency = best.data().currency();
        if (!currency.isBlank()) {
            sb.append(PromptLabels.get("context_builder.042")).append(currency).append(PromptLabels.get("context_builder.043"));
        }
        // 当前地区设定在前，随后附上级地区（如 米特区 → 柏林 → 德国）的设定摘要
        for (int i = lineage.size() - 1; i >= 0; i--) {
            ActorView region = lineage.get(i);
            String lore = regionLore(region);
            if (lore.isBlank()) continue;
            if (sb.length() > 0) sb.append("\n");
            if (!region.id().equals(best.id())) sb.append(PromptLabels.get("context_builder.044")).append(region.name()).append(PromptLabels.get("context_builder.045"));
            sb.append(lore.trim());
        }
        return sb.length() == 0 ? java.util.Optional.empty() : java.util.Optional.of(sb.toString());
    }

    String regionLore(ActorView region) {
        var tb = contentStore.findTextBlockByOwnerIdAndField(region.id(), "lore");
        if (tb.isPresent() && tb.get().getContent() != null && !tb.get().getContent().isBlank()) {
            return tb.get().getContent();
        }
        List<String> common = region.data().commonKnowledge();
        if (!common.isEmpty()) {
            List<String> parts = new ArrayList<>();
            for (String item : common) {
                if (item != null && !item.isBlank()) parts.add(item);
            }
            if (!parts.isEmpty()) return PromptLabels.get("context_builder.046") + String.join(PromptLabels.get("context_builder.047"), parts);
        }
        return "";
    }
    /** 路人模板目录：给 GM/记录员/审校提供可选 template id，不在 Java 里写死任何模板 id */
    String transientTemplateBlock() {
        List<Map<String, Object>> catalog = transientActorService.transientTemplateCatalog();
        if (catalog.isEmpty()) return "";
        StringBuilder sb = new StringBuilder(PromptLabels.get("context_builder.061"));
        for (Map<String, Object> e : catalog) {
            sb.append("- ").append(e.get("id")).append(PromptLabels.get("context_builder.011")).append(e.get("name"));
            Object tags = e.get("tags");
            if (tags instanceof List<?> tl && !tl.isEmpty()) {
                List<String> ts = new ArrayList<>();
                for (Object o : tl) if (o != null) ts.add(String.valueOf(o));
                if (!ts.isEmpty()) sb.append(PromptLabels.get("context_builder.062")).append(String.join(PromptLabels.get("context_builder.022"), ts));
            }
            if (Boolean.TRUE.equals(e.get("default"))) sb.append(PromptLabels.get("context_builder.063"));
            if (e.get("description") != null && !String.valueOf(e.get("description")).isBlank()) {
                sb.append(PromptLabels.get("context_builder.056")).append(e.get("description"));
            }
            sb.append("\n");
        }
        return sb.toString();
    }
    /** 从结局规则表里抽出需要记录员登记的关键 flag 及其说明 */
    String flagHints(SaveState st) {
        String arcId = SaveStateData.of(st).activeArc();
        Arc arc = arcStore.findArcById(arcId).orElse(null);
        if (arc == null) return "";
        List<Map<String, Object>> endings = ArcData.of(arc).endings();
        if (endings.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (Object eo : endings) {
            if (!(eo instanceof Map<?, ?> e) || !(e.get("rules") instanceof List<?> rules)) continue;
            for (Object ro : rules) {
                if (!(ro instanceof Map<?, ?> r) || r.get("flag") == null) continue;
                String k = String.valueOf(r.get("flag"));
                if (!seen.add(k)) continue;
                sb.append("- ").append(k).append(PromptLabels.get("context_builder.011")).append(r.get("hint") != null ? r.get("hint") : PromptLabels.get("context_builder.064")).append("\n");
            }
        }
        return sb.toString();
    }
    String nameOf(String actorId) {
        if (actorId == null) return PromptLabels.get("context_builder.065");
        return actorReader.find(actorId).map(ActorView::name).orElse(actorId);
    }
    /** 敌方动向：每个反派当前阶段与下一步（用于提示玩家“放任不管会怎样”） */
    String threatBlock(SaveState st) {
        return threatBlock(st, SaveStateData.of(st).npcStatus());
    }

    String threatBlock(SaveState st, Map<?, ?> status) {
        SaveStateData data = SaveStateData.of(st);
        String arcId = data.activeArc();
        Arc arc = arcStore.findArcById(arcId).orElse(null);
        if (arc == null) return "";
        List<Map<String, Object>> list = ArcData.of(arc).threats();
        if (list.isEmpty()) return "";
        Map<?, ?> prog = data.threatProgress();
        StringBuilder sb = new StringBuilder();
        boolean any = false;
        for (Object o : list) {
            if (!(o instanceof Map<?, ?> m)) continue;
            String name = String.valueOf(m.get("name"));
            Object stt = status.get(name);
            if ("captured".equals(stt) || "dead".equals(stt)) continue;
            boolean away = "left".equals(stt);
            List<?> steps = m.get("steps") instanceof List<?> l ? l : List.of();
            int step = 0;
            if (prog.get(name) instanceof Map<?, ?> pm && pm.get("step") instanceof Number n) step = n.intValue();
            String cur = step > 0 && step - 1 < steps.size() ? String.valueOf(steps.get(step - 1)) : PromptLabels.get("context_builder.066");
            String next = step < steps.size() ? String.valueOf(steps.get(step)) : "";
            if (!any) { sb.append(PromptLabels.get("context_builder.067")); any = true; }
            sb.append("- ").append(name).append(away ? PromptLabels.get("context_builder.068") : "").append(PromptLabels.get("context_builder.069")).append(cur).append(PromptLabels.get("context_builder.070"));
            if (m.get("places") instanceof List<?> pl && !pl.isEmpty()) {
                int pi = Math.min(step, pl.size() - 1);
                sb.append(PromptLabels.get("context_builder.071")).append(pl.get(pi));
            }
            if (!next.isEmpty()) sb.append(PromptLabels.get("context_builder.072")).append(next).append(PromptLabels.get("context_builder.070"));
            sb.append("\n");
        }
        return any ? sb.toString() : "";
    }
    String lockedFactsBlock(SaveState st) {
        SaveStateData data = SaveStateData.of(st);
        String arcId = data.activeArc();
        int ord = data.nodeOrd();
        List<ArcNode> nodes = arcStore.findNodesByArcIdOrderByOrdAsc(arcId);
        List<String> passedIds = new ArrayList<>();
        for (int i = 0; i < Math.min(ord + 1, nodes.size()); i++) passedIds.add(nodes.get(i).getId());
        StringBuilder locked = new StringBuilder();
        for (WorldFact f : contentStore.findAllWorldFacts()) {
            String lk = f.getLockedUntil();
            if (lk != null && !passedIds.contains(lk)) locked.append("- ").append(f.getText()).append("\n");
        }
        return locked.toString();
    }
    /** 新增自定义主角且原主角保留为 NPC/队友时，提醒各层区分当前主角与被保留的原主角 */
    String customPlayerNote(SaveState st) {
        if (st == null) return "";
        Map<String, Object> m = SaveStateData.of(st).customPlayer();
        if (!"new".equals(String.valueOf(m.get("mode")))) return "";
        String actorId = m.get("actorId") == null ? "" : String.valueOf(m.get("actorId"));
        String originalId = m.get("originalPlayerId") == null ? "" : String.valueOf(m.get("originalPlayerId"));
        ActorView p = actorId.isBlank() ? null : actorReader.find(actorId).orElse(null);
        ActorView o = originalId.isBlank() ? null : actorReader.find(originalId).orElse(null);
        if (p == null || o == null) return "";
        boolean asParty = "party".equals(String.valueOf(m.get("keepOriginalAs")));
        StringBuilder sb = new StringBuilder(PromptLabels.get("context_builder.089"));
        sb.append(PromptLabels.get("context_builder.090")).append(p.name()).append(PromptLabels.get("context_builder.082")).append(p.id()).append(PromptLabels.get("context_builder.091"));
        sb.append(PromptLabels.get("context_builder.092")).append(o.name()).append(PromptLabels.get("context_builder.082")).append(o.id()).append(PromptLabels.get("context_builder.093"))
                .append(asParty ? PromptLabels.get("context_builder.094") : PromptLabels.get("context_builder.095")).append(PromptLabels.get("context_builder.096"));
        sb.append(PromptLabels.get("context_builder.097")).append(o.name()).append(PromptLabels.get("context_builder.098"))
                .append(p.name()).append(PromptLabels.get("context_builder.099")).append(o.name())
                .append(PromptLabels.get("context_builder.100")).append(p.name()).append(PromptLabels.get("context_builder.101"));
        return sb.toString();
    }
    /** 主角档案（支持开局自定义主角卡） */
    String playerCardBlock(SaveState st) {
        ActorView p = actorReader.find(st.getPlayerId()).orElse(null);
        if (p == null) return "";
        ActorData card = p.data();
        StringBuilder sb = new StringBuilder(PromptLabels.get("context_builder.008")).append(p.name()).append(PromptLabels.get("context_builder.102"));
        Map<String, Object> secInfo = knowledgeService.secretInfoView(p);
        sb.append(PromptLabels.get("context_builder.103")).append(p.name()).append(PromptLabels.get("context_builder.082")).append(p.id()).append(PromptLabels.get("context_builder.005"));
        if (secInfo.get("trueName") != null && !String.valueOf(secInfo.get("trueName")).isBlank()
                && !String.valueOf(secInfo.get("trueName")).equals(p.name())) {
            sb.append(PromptLabels.get("context_builder.104")).append(secInfo.get("trueName"));
        }
        sb.append("\n");
        String role = card.role();
        if (!role.isBlank()) sb.append(PromptLabels.get("context_builder.105")).append(role).append("\n");
        if (secInfo.get("trueIdentity") != null && !String.valueOf(secInfo.get("trueIdentity")).isBlank()) {
            String ti = String.valueOf(secInfo.get("trueIdentity"));
            if (!ti.equals(role)) sb.append(PromptLabels.get("context_builder.106")).append(ti).append("\n");
        }
        String gender = card.gender();
        String age = card.age();
        String ga = "";
        if (!gender.isBlank()) ga += gender;
        if (!age.isBlank()) ga += (ga.isBlank() ? "" : " / ") + age;
        if (!ga.isBlank()) sb.append(PromptLabels.get("context_builder.107")).append(ga).append("\n");
        String appearance = card.appearance();
        if (!appearance.isBlank()) sb.append(PromptLabels.get("context_builder.108")).append(appearance).append("\n");
        List<String> abilities = card.abilities();
        if (!abilities.isEmpty()) {
            sb.append(PromptLabels.get("context_builder.109")).append(String.join(PromptLabels.get("context_builder.047"), abilities)).append("\n");
        }
        List<String> itemNames = card.itemNames();
        if (!itemNames.isEmpty()) sb.append(PromptLabels.get("context_builder.110")).append(String.join(PromptLabels.get("context_builder.022"), itemNames)).append("\n");
        Map<String, Object> cover = card.cover();
        if (!cover.isEmpty()) {
            sb.append(PromptLabels.get("context_builder.111")).append(cover.get("name") == null ? "" : cover.get("name"));
            if (cover.get("job") != null) sb.append(PromptLabels.get("context_builder.056")).append(cover.get("job"));
            if (cover.get("language") != null) sb.append(PromptLabels.get("context_builder.056")).append(cover.get("language"));
            sb.append("\n");
        }
        if (card.motives().get("current") instanceof Map<?, ?> cur && cur.get("text") != null) {
            sb.append(PromptLabels.get("context_builder.112")).append(cur.get("text")).append("\n");
        }
        List<String> constraints = card.constraints();
        if (!constraints.isEmpty()) {
            sb.append(PromptLabels.get("context_builder.113")).append(String.join(PromptLabels.get("context_builder.047"), constraints)).append("\n");
        }
        contentStore.findTextBlockByOwnerIdAndField(p.id(), "persona").ifPresent(tb -> {
            String t = tb.getContent().replaceAll("\\s+", " ").trim();
            if (t.length() > 300) t = t.substring(0, 300) + PromptLabels.get("context_builder.006");
            sb.append(PromptLabels.get("context_builder.114")).append(t).append("\n");
        });
        return sb.toString();
    }
    /** 角色知识边界：每个 AI 角色可见的信念/组织知识/亲历事件（防止 NPC 全知泄密） */
    String knowledgeBlock(SaveState st) {
        return knowledgeBlock(st, null);
    }

    String knowledgeBlock(SaveState st, Set<String> onlyActorIds) {
        StringBuilder sb = new StringBuilder();
        for (ActorView a : actorReader.allIndividuals()) {
            if (a.kind() != ActorKind.INDIVIDUAL || a.control() == Control.PLAYER) continue;
            if (onlyActorIds != null && !onlyActorIds.contains(a.id())) continue;
            List<String> lines = knowledgeService.knowledgeLines(a.id(), st);
            if (lines.isEmpty()) continue;
            sb.append("- ").append(a.name()).append(PromptLabels.get("context_builder.011"));
            List<String> limited = lines.subList(0, Math.min(12, lines.size()));
            sb.append(String.join(PromptLabels.get("context_builder.047"), limited)).append("\n");
        }
        return sb.length() == 0 ? "" : PromptLabels.get("context_builder.115") + sb;
    }
    /** 进行中的意图/差事（队友或 NPC 正在推进的目标） */
    String intentBlock(SaveState st) {
        Map<String, Object> intents = SaveStateData.of(st).intents();
        if (intents.isEmpty()) return "";
        StringBuilder sb = new StringBuilder(PromptLabels.get("context_builder.116"));
        boolean any = false;
        for (Map.Entry<String, Object> en : intents.entrySet()) {
            if (!(en.getValue() instanceof Map<?, ?> im)) continue;
            Object statusObj = im.get("status");
            if (!"active".equals(statusObj == null ? "active" : String.valueOf(statusObj))) continue;
            List<?> steps = im.get("steps") instanceof List<?> sl ? sl : List.of();
            int step = StateData.num(im.get("step"), 0);
            String cur = step > 0 && step - 1 < steps.size() ? String.valueOf(steps.get(step - 1)) : PromptLabels.get("context_builder.117");
            String next = step < steps.size() ? String.valueOf(steps.get(step)) : "";
            sb.append("- ").append(im.get("owner") == null ? "?" : im.get("owner"))
              .append(PromptLabels.get("context_builder.118")).append(im.get("goal") == null ? "" : im.get("goal"))
              .append(PromptLabels.get("context_builder.119")).append(cur).append(PromptLabels.get("context_builder.070"));
            if (!next.isEmpty()) sb.append(PromptLabels.get("context_builder.072")).append(next).append(PromptLabels.get("context_builder.070"));
            sb.append("\n");
            any = true;
        }
        return any ? sb.toString() : "";
    }
    /**
     * 队伍 + 临时同行者区块。forReview=false 用于事实层（带角色 id/身份），true 用于审校（精简版）。
     * 远程角色由角色卡配置（data.remote 或身份含“远程”）决定，不再写死 id。
     */
    String teamBlock(SaveState st, boolean forReview) {
        return teamBlock(st, forReview, SaveStateData.of(st).partyStatus());
    }

    String teamBlock(SaveState st, boolean forReview, Map<?, ?> pst) {
        List<String> party = SaveStateData.of(st).party();
        if (party.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        sb.append(forReview ? PromptLabels.get("context_builder.120")
                : PromptLabels.get("context_builder.121"));
        java.util.Set<String> listed = new java.util.HashSet<>();
        for (String pid : party) {
            ActorView a = actorReader.find(pid).orElse(null);
            if (a == null) continue;
            String role = a.role();
            boolean remote = a.remote();
            String stateText;
            if (remote) stateText = PromptLabels.get("context_builder.122");
            else if (pst.get(a.name()) instanceof Map<?, ?> em) {
                String mode = String.valueOf(em.get("mode"));
                String where = em.get("where") == null ? "" : String.valueOf(em.get("where"));
                if ("with".equals(mode)) stateText = forReview ? PromptLabels.get("context_builder.123") : PromptLabels.get("context_builder.124");
                else if ("remote".equals(mode)) stateText = PromptLabels.get("context_builder.125") + (where.isBlank() ? "" : PromptLabels.get("context_builder.011") + where);
                else stateText = PromptLabels.get("context_builder.126") + (where.isBlank() ? "" : PromptLabels.get("context_builder.011") + where);
            } else stateText = forReview ? PromptLabels.get("context_builder.123") : PromptLabels.get("context_builder.124");
            if (forReview) sb.append("- ").append(a.name()).append(PromptLabels.get("context_builder.011")).append(stateText).append("\n");
            else sb.append("- ").append(a.name()).append(PromptLabels.get("context_builder.082")).append(a.id()).append(PromptLabels.get("context_builder.127")).append(role)
                    .append(PromptLabels.get("context_builder.056")).append(stateText).append("\n");
            listed.add(a.name());
        }
        // partyStatus 里不在 party 名单上的（临时随行路人等）
        for (Map.Entry<?, ?> en : pst.entrySet()) {
            String nm = String.valueOf(en.getKey());
            if (listed.contains(nm)) continue;
            if (!(en.getValue() instanceof Map<?, ?> em)) continue;
            String mode = String.valueOf(em.get("mode"));
            String where = em.get("where") == null ? "" : String.valueOf(em.get("where"));
            if (forReview) {
                String stt = "with".equals(mode) ? PromptLabels.get("context_builder.123") : ("remote".equals(mode) ? PromptLabels.get("context_builder.128") : PromptLabels.get("context_builder.129"));
                if (!where.isBlank()) stt += PromptLabels.get("context_builder.011") + where;
                sb.append("- ").append(nm).append(PromptLabels.get("context_builder.130")).append(stt).append("\n");
            } else {
                ActorView a = actorReader.find(nm).orElse(null);
                String id = a == null ? "-" : a.id();
                String stt = "with".equals(mode) ? PromptLabels.get("context_builder.131")
                        : ("remote".equals(mode) ? PromptLabels.get("context_builder.128") : PromptLabels.get("context_builder.132"));
                if (!where.isBlank()) stt += PromptLabels.get("context_builder.011") + where;
                sb.append("- ").append(nm).append(PromptLabels.get("context_builder.082")).append(id).append(PromptLabels.get("context_builder.133")).append(stt).append("\n");
            }
        }
        return sb.toString();
    }
    /** 审校用：回合前 npcStatus 叠加本回合 deltas.npc_status 后的生效状态 */
    Map<String, Object> effectiveNpcStatus(SaveState st, JsonNode deltas) {
        Map<String, Object> out = new java.util.LinkedHashMap<>(SaveStateData.of(st).npcStatus());
        if (deltas != null && deltas.path("npc_status").isObject()) {
            deltas.path("npc_status").fields().forEachRemaining(e -> {
                String v = npcStatusService.normalizeStatus(e.getValue().asText(""));
                if (v != null) out.put(canonicalName(e.getKey()), v);
            });
        }
        return out;
    }

    private String canonicalName(String raw) {
        if (raw == null || raw.isBlank()) return raw;
        String key = raw.trim();
        return actorReader.find(key).map(ActorView::name).orElse(key);
    }

}
