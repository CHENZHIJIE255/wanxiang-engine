package com.wanxiang.engine.service.context;

import com.wanxiang.engine.domain.event.Memory;

import com.wanxiang.engine.domain.actor.Actor;

import com.wanxiang.engine.domain.state.SaveState;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanxiang.engine.domain.shared.*;
import com.wanxiang.engine.domain.actor.Belief;
import com.wanxiang.engine.domain.arc.ArcNode;
import com.wanxiang.engine.domain.arc.ArcClue;
import com.wanxiang.engine.service.RegionHierarchy;
import com.wanxiang.engine.service.character.CharacterAgentService;
import com.wanxiang.engine.service.knowledge.KnowledgeBase;
import com.wanxiang.engine.service.knowledge.KnowledgeService;
import com.wanxiang.engine.service.prompt.PromptLabels;
import com.wanxiang.engine.service.read.ActorReader;
import com.wanxiang.engine.service.read.ActorView;
import com.wanxiang.engine.service.state.SaveStateData;
import com.wanxiang.engine.service.store.ArcStore;
import com.wanxiang.engine.service.store.BeliefStore;
import com.wanxiang.engine.service.store.MemoryStore;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** 上下文拼装：事实/认知、角色档案、状态、物品、锚点、线索、记忆、场景、输入 */
@Service
@RequiredArgsConstructor
public class ContextBuilder {

    private final ArcStore arcStore;
    private final BeliefStore beliefStore;
    private final ActorReader actorReader;
    private final MemoryStore memoryStore;
    private final ObjectMapper om;
    private final KnowledgeBase knowledgeBase;
    private final KnowledgeService knowledgeService;
    private final ContextBlockBuilder blockBuilder;
    private final ContextReviewBuilder reviewBuilder;

    public String build(SaveState st, String input) throws Exception {
        SaveStateData data = SaveStateData.of(st);
        String arcId = data.activeArc();
        int ord = data.nodeOrd();
        List<ArcNode> nodes = arcStore.findNodesByArcIdOrderByOrdAsc(arcId);
        String playerId = st.getPlayerId() == null ? "" : st.getPlayerId();
        String playerName = nameOf(playerId);
        StringBuilder sb = new StringBuilder();

        // ---- 场景引子：时间 / 地点 / 当前地区设定 ----
        sb.append(PromptLabels.get("context_builder.001")).append(st.getDay()).append(PromptLabels.get("context_builder.002"))
                .append(String.format("%02d:%02d", st.getHour(), st.getMinute())).append("\n");
        String locText = locationText(st, data);
        sb.append(PromptLabels.get("context_builder.003")).append(locText);
        List<ActorView> regions = actorReader.regions();
        ActorView currentRegion = RegionHierarchy.resolveBestView(regions, locText,
                st.getLocationId() == null ? "" : String.valueOf(st.getLocationId()));
        if (currentRegion != null) {
            String regionPath = RegionHierarchy.lineagePathLabel(currentRegion, RegionHierarchy.byViewId(regions));
            if (!regionPath.isBlank()) sb.append(PromptLabels.get("context_builder.004")).append(regionPath).append(PromptLabels.get("context_builder.005"));
        }
        sb.append("\n");
        blockBuilder.resolveLocationLore(st, locText).ifPresent(rawLore -> {
            String t = rawLore.replaceAll("\\s+", " ").trim();
            if (t.length() > 800) t = t.substring(0, 800) + PromptLabels.get("context_builder.006");
            sb.append(PromptLabels.get("context_builder.007")).append(t).append("\n");
        });

        // ---- 主角认知（事实层需要知道 playerName 知道什么）----
        List<Belief> beliefs = beliefStore.findByHolderId(playerId);
        if (!beliefs.isEmpty()) {
            sb.append(PromptLabels.get("context_builder.008")).append(playerName).append(PromptLabels.get("context_builder.009"));
            for (Belief b : beliefs) sb.append("- ").append(b.getText()).append("\n");
        }

        sb.append(blockBuilder.playerCardBlock(st));
        sb.append(blockBuilder.customPlayerNote(st));

        // ---- 你的队伍 + 临时同行者 ----
        sb.append(blockBuilder.teamBlock(st, false));

        // ---- 可用路人模板（new_actors 可选 template）----
        sb.append(blockBuilder.transientTemplateBlock());

        // 事实层 GM 只做世界/场景模拟，不再混入所有 AI 角色的信念/知识汇总；
        // NPC 台词与反应由各自角色 Agent 按知识切片产出（见 CharacterAgentService）。

        // ---- 资料目录（可查 key 一览；具体内容按需 want）----
        sb.append(knowledgeBase.docCatalog(playerName));

        // ---- 状态快照 ----
        Map<String, Object> npcStatus = data.npcStatus();
        if (!npcStatus.isEmpty()) {
            sb.append(PromptLabels.get("context_builder.010"));
            npcStatus.forEach((k, v) -> sb.append("- ").append(k).append(PromptLabels.get("context_builder.011")).append(v).append("\n"));
        }
        List<String> notices = data.anchorNotices();
        if (!notices.isEmpty()) {
            sb.append(PromptLabels.get("context_builder.012"));
            for (String n : notices) sb.append("- ").append(n).append("\n");
        }
        List<String> scheduled = data.scheduledNotices();
        if (!scheduled.isEmpty()) {
            sb.append(PromptLabels.get("context_builder.013"));
            for (String n : scheduled) sb.append("- ").append(n).append("\n");
        }
        List<String> threatNotices = data.threatNotices();
        if (!threatNotices.isEmpty()) {
            sb.append(PromptLabels.get("context_builder.014"));
            for (String n : threatNotices) sb.append("- ").append(n).append("\n");
        }
        List<String> reactionNotices = data.reactionNotices();
        if (!reactionNotices.isEmpty()) {
            sb.append(PromptLabels.get("context_builder.015"));
            for (String r : reactionNotices) sb.append("- ").append(r).append("\n");
        }
        List<String> intentNotices = data.intentNotices();
        if (!intentNotices.isEmpty()) {
            sb.append(PromptLabels.get("context_builder.016"));
            for (String r : intentNotices) sb.append("- ").append(r).append("\n");
        }
        List<String> offscreenNotices = data.offscreenNotices();
        if (!offscreenNotices.isEmpty()) {
            sb.append(PromptLabels.get("context_builder.017")).append(playerName)
              .append(PromptLabels.get("context_builder.018"))
              .append(playerName).append(PromptLabels.get("context_builder.019"));
            for (String r : offscreenNotices) sb.append("- ").append(r).append("\n");
        }
        sb.append(blockBuilder.threatBlock(st));
        sb.append(blockBuilder.intentBlock(st));

        List<Map<String, Object>> inventory = data.inventory();
        if (!inventory.isEmpty()) {
            List<String> parts = new java.util.ArrayList<>();
            for (Map<String, Object> item : inventory) parts.add(item.get("name") + PromptLabels.get("context_builder.020") + item.get("count"));
            sb.append(PromptLabels.get("context_builder.021")).append(String.join(PromptLabels.get("context_builder.022"), parts)).append("\n");
        }
        Map<String, Object> flags = data.flags();
        if (!flags.isEmpty()) {
            List<String> parts = new java.util.ArrayList<>();
            flags.forEach((k, v) -> parts.add(k + "=" + v));
            int from = Math.max(0, parts.size() - 20);
            sb.append(PromptLabels.get("context_builder.023")).append(String.join(PromptLabels.get("context_builder.024"), parts.subList(from, parts.size()))).append("\n");
        }
        List<String> dynFacts = data.facts();
        if (!dynFacts.isEmpty()) {
            List<String> active = blockBuilder.activeDynamicFacts(dynFacts);
            if (!active.isEmpty()) {
                sb.append(PromptLabels.get("context_builder.025"));
                int from = Math.max(0, active.size() - 15);
                for (int i = from; i < active.size(); i++) sb.append("- ").append(active.get(i)).append("\n");
            }
        }
        String summary = data.summary();
        if (!summary.isBlank()) sb.append(PromptLabels.get("context_builder.026")).append(summary).append("\n");
        List<Memory> mems = memoryStore.findByActorIdOrderBySalienceDesc(playerId);
        if (!mems.isEmpty()) {
            sb.append(PromptLabels.get("context_builder.027"));
            for (Memory m : mems.stream().limit(4).toList()) sb.append("- ").append(m.getNote()).append("\n");
        }

        // ---- 当前场面 / 节点 ----
        String ending = data.ending();
        String lastScene = data.lastScene();
        if (ending != null) {
            sb.append(PromptLabels.get("context_builder.028")).append(ending).append(PromptLabels.get("context_builder.029"));
            sb.append(PromptLabels.get("context_builder.030"));
        } else if (ord < nodes.size()) {
            ArcNode n = nodes.get(ord);
            if (lastScene != null && !lastScene.isBlank()) {
                sb.append(PromptLabels.get("context_builder.031")).append(lastScene).append("\n");
                Object goal = n.getTrigger() == null ? null : n.getTrigger().get("goal");
                if (goal != null && !String.valueOf(goal).isBlank()) sb.append(PromptLabels.get("context_builder.032")).append(goal).append("\n");
            } else {
                sb.append(PromptLabels.get("context_builder.033")).append(n.getScene()).append("\n");
                sb.append(PromptLabels.get("context_builder.034"));
                if (n.getRaw() != null) {
                    JsonNode arr = om.readTree(n.getRaw());
                    for (JsonNode o : arr) {
                        sb.append("- ").append(o.path("kind").asText("talk")).append("|").append(o.path("text").asText()).append("\n");
                    }
                }
                Object firstGoal = n.getTrigger() == null ? null : n.getTrigger().get("goal");
                if (firstGoal != null) sb.append(PromptLabels.get("context_builder.032")).append(firstGoal).append("\n");
            }
            sb.append(PromptLabels.get("context_builder.035")).append(n.getId()).append(PromptLabels.get("context_builder.036")).append(ord + 1).append("/").append(nodes.size()).append(PromptLabels.get("context_builder.037"));
            List<String> clueTexts = new java.util.ArrayList<>();
            for (ArcClue c : arcStore.findCluesByArcId(arcId)) if (c.isUnlocked()) clueTexts.add(c.getContent());
            if (!clueTexts.isEmpty()) {
                sb.append(PromptLabels.get("context_builder.038"));
                for (String c : clueTexts) sb.append("- ").append(c).append("\n");
            }
        } else {
            sb.append(PromptLabels.get("context_builder.039"));
        }
        String hints = blockBuilder.flagHints(st);
        if (!hints.isEmpty()) {
            sb.append(PromptLabels.get("context_builder.040")).append(hints);
        }
        sb.append(PromptLabels.get("context_builder.008")).append(playerName).append(PromptLabels.get("context_builder.041")).append(input).append("\n");
        return sb.toString();
    }

    public String buildStateInput(SaveState st, String narration, String input) throws Exception {
        SaveStateData data = SaveStateData.of(st);
        String protagonist = blockBuilder.nameOf(st.getPlayerId());
        String arcId = data.activeArc();
        int ord = data.nodeOrd();
        List<ArcNode> nodes = arcStore.findNodesByArcIdOrderByOrdAsc(arcId);
        StringBuilder sb = new StringBuilder();
        sb.append(PromptLabels.get("context_builder.048")).append(st.getDay()).append(PromptLabels.get("context_builder.002")).append(String.format("%02d:%02d", st.getHour(), st.getMinute())).append("\n");
        String locName = data.location();
        sb.append(PromptLabels.get("context_builder.003")).append(locName != null ? locName : st.getLocationId()).append("\n");
        if (ord < nodes.size()) {
            ArcNode n = nodes.get(ord);
            sb.append(PromptLabels.get("context_builder.049")).append(n.getId()).append(PromptLabels.get("context_builder.036")).append(ord + 1).append("/").append(nodes.size())
              .append(ord + 1 >= nodes.size() ? PromptLabels.get("context_builder.050") : PromptLabels.get("context_builder.051")).append(PromptLabels.get("context_builder.037"));
            Object g = n.getTrigger() == null ? null : n.getTrigger().get("goal");
            if (g != null) sb.append(PromptLabels.get("context_builder.032")).append(g).append("\n");
        } else {
            sb.append(PromptLabels.get("context_builder.052"));
        }
        List<String> facts = data.facts();
        if (!facts.isEmpty()) {
            List<String> active = blockBuilder.activeDynamicFacts(facts);
            if (!active.isEmpty()) {
                sb.append(PromptLabels.get("context_builder.053"));
                int from = Math.max(0, active.size() - 20);
                for (int i = from; i < active.size(); i++) sb.append("- ").append(active.get(i)).append("\n");
            }
        }
        // 记录员只从叙事里记账，不需要看到敌方后台/隐藏威胁名单
        sb.append(blockBuilder.intentBlock(st));
        sb.append(blockBuilder.customPlayerNote(st));
        sb.append(PromptLabels.get("context_builder.054"));
        Map<String, Object> nsm = data.npcStatus();
        sb.append("- ").append(protagonist).append(PromptLabels.get("context_builder.055"));
        java.util.Set<String> partyIds = new java.util.HashSet<>(data.party());
        for (ActorView a : actorReader.allIndividuals()) {
            if (a.kind() != ActorKind.INDIVIDUAL || a.control() != Control.AI) continue;
            // 记录员只需要处理玩家已知/在场/有状态的角色，未识破的隐藏角色不直接列真名
            if (!knowledgeService.knownToPlayerView(a, st) && !partyIds.contains(a.id()) && !nsm.containsKey(a.name())) continue;
            sb.append("- ").append(a.name()).append(PromptLabels.get("context_builder.056"));
            List<String> aliases = a.aliases();
            if (!aliases.isEmpty()) sb.append(String.join(PromptLabels.get("context_builder.022"), aliases));
            else sb.append("-");
            Object stv = nsm.get(a.name());
            sb.append(PromptLabels.get("context_builder.056")).append(stv == null ? "free" : stv).append("\n");
        }
        // 记录员需要知道队伍/临时同行者的当前状态，避免把非队伍角色或主角写进 party_status
        sb.append(blockBuilder.teamBlock(st, true));
        sb.append(blockBuilder.transientTemplateBlock());
        List<Map<String, Object>> inventory = data.inventory();
        if (!inventory.isEmpty()) {
            List<String> parts = new java.util.ArrayList<>();
            for (Map<String, Object> item : inventory) parts.add(item.get("name") + PromptLabels.get("context_builder.020") + item.get("count"));
            sb.append(PromptLabels.get("context_builder.008")).append(protagonist).append(PromptLabels.get("context_builder.057")).append(String.join(PromptLabels.get("context_builder.022"), parts)).append("\n");
        }
        Map<String, Object> flags = data.flags();
        if (!flags.isEmpty()) {
            List<String> parts = new java.util.ArrayList<>();
            flags.forEach((k, v) -> parts.add(k + "=" + v));
            int from = Math.max(0, parts.size() - 20);
            sb.append(PromptLabels.get("context_builder.023")).append(String.join(PromptLabels.get("context_builder.024"), parts.subList(from, parts.size()))).append("\n");
        }
        List<Memory> mems = memoryStore.findByActorIdOrderBySalienceDesc(st.getPlayerId() == null ? "" : st.getPlayerId());
        if (!mems.isEmpty()) {
            sb.append(PromptLabels.get("context_builder.058"));
            for (Memory m : mems.stream().limit(6).toList()) sb.append("- ").append(m.getNote()).append("\n");
        }
        String hints = blockBuilder.flagHints(st);
        if (!hints.isEmpty()) {
            sb.append(PromptLabels.get("context_builder.059")).append(hints);
        }
        sb.append(PromptLabels.get("context_builder.008")).append(protagonist).append(PromptLabels.get("context_builder.041")).append(input).append("\n");
        sb.append(PromptLabels.get("context_builder.060")).append(narration).append("\n");
        return sb.toString();
    }

    public String buildReviewInput(SaveState st, String narration, JsonNode options, JsonNode deltas,
                                   String playerInput, JsonNode facts) throws Exception {
        return reviewBuilder.buildReviewInput(st, narration, options, deltas, playerInput, facts);
    }

    public String buildKnowledgeReviewInput(SaveState st, String narration, JsonNode options, JsonNode deltas,
                                            String playerInput, JsonNode facts) throws Exception {
        return reviewBuilder.buildKnowledgeReviewInput(st, narration, options, deltas, playerInput, facts);
    }

    public String buildNarrativeReviewInput(SaveState st, String narration, JsonNode options, JsonNode deltas,
                                            String playerInput, JsonNode facts) throws Exception {
        return reviewBuilder.buildNarrativeReviewInput(st, narration, options, deltas, playerInput, facts);
    }

    /** 给叙事层的输入：玩家认知 + 事实清单（含 visible/player_sees）+ 上一段叙事 + 节点目标 + 玩家输入 */
    public String buildNarrativeInput(SaveState st, JsonNode factOut, String playerInput) throws Exception {
        StringBuilder sb = new StringBuilder();
        String playerId = st.getPlayerId() == null ? "" : st.getPlayerId();
        String playerName = nameOf(playerId);
        sb.append(PromptLabels.get("context_builder.008")).append(playerName).append(PromptLabels.get("context_builder.009"));
        List<Belief> beliefs = beliefStore.findByHolderId(playerId);
        if (beliefs.isEmpty()) sb.append(PromptLabels.get("context_builder.134"));
        for (Belief b : beliefs) sb.append("- ").append(b.getText()).append("\n");

        JsonNode facts = factOut == null ? null : factOut.path("facts");
        // 叙事层只能看到玩家感知到的部分（玩家也只是普通观察者）：
        // perceived_by 不含玩家的丢弃；full 也按玩家认知改写称呼，避免带出未识破真名；
        // partial 保留稳定 actorId + 玩家已知称呼/通用未知标签，只给 player_sees；hidden/未知可见性丢弃。
        ActorView narrativePlayer = actorReader.find(playerId).orElse(null);
        com.fasterxml.jackson.databind.node.ArrayNode safe = om.createArrayNode();
        if (facts != null && facts.isArray()) {
            for (JsonNode f : facts) {
                if (narrativePlayer != null && !KnowledgeService.perceivesFactView(narrativePlayer, f)) continue;
                String vis = f.path("visible").asText("full");
                if ("full".equals(vis)) {
                    com.fasterxml.jackson.databind.node.ObjectNode fc = f.deepCopy();
                    fc.remove("perceived_by"); // 内部感知者元数据不给叙事层
                    String actorId = f.path("actor").asText("");
                    ActorView subject = actorId.isBlank() ? null : actorReader.find(actorId).orElse(null);
                    // 即使 visible=full，称呼也必须走观察者视角显示名；无法解析时使用未知标签而不是模型给的名字
                    fc.put("name", subject == null
                            ? PromptLabels.get("context_builder.136")
                            : knowledgeService.displayNameForView(playerId, subject));
                    safe.add(fc);
                } else if ("partial".equals(vis)) {
                    String sees = f.path("player_sees").asText("");
                    if (sees.isBlank()) continue;
                    com.fasterxml.jackson.databind.node.ObjectNode c = om.createObjectNode();
                    c.put("visible", "partial");
                    String actorId = f.path("actor").asText("");
                    ActorView subject = actorId.isBlank() ? null : actorReader.find(actorId).orElse(null);
                    if (!actorId.isBlank()) c.put("actor", actorId);
                    c.put("name", subject == null
                            ? PromptLabels.get("context_builder.135")
                            : knowledgeService.displayNameForView(playerId, subject));
                    c.put("player_sees", sees);
                    safe.add(c);
                }
            }
        }
        sb.append(PromptLabels.get("context_builder.137"));
        sb.append(om.writerWithDefaultPrettyPrinter().writeValueAsString(safe)).append("\n");

        sb.append(PromptLabels.get("context_builder.048")).append(st.getDay()).append(PromptLabels.get("context_builder.002")).append(String.format("%02d:%02d", st.getHour(), st.getMinute())).append("\n");
        SaveStateData data = SaveStateData.of(st);
        String locText = locationText(st, data);
        sb.append(PromptLabels.get("context_builder.003")).append(locText).append("\n");
        sb.append(blockBuilder.customPlayerNote(st));

        String last = data.lastScene();
        if (!last.isBlank()) sb.append(PromptLabels.get("context_builder.031")).append(last).append("\n");

        String arcId = data.activeArc();
        int ord = data.nodeOrd();
        List<ArcNode> nodes = arcStore.findNodesByArcIdOrderByOrdAsc(arcId);
        if (ord < nodes.size()) {
            ArcNode n = nodes.get(ord);
            Object g = n.getTrigger() == null ? null : n.getTrigger().get("goal");
            sb.append(PromptLabels.get("context_builder.032")).append(g != null ? g : PromptLabels.get("context_builder.077")).append("\n");
        }
        sb.append(PromptLabels.get("context_builder.008")).append(playerName).append(PromptLabels.get("context_builder.041")).append(playerInput).append("\n");
        return sb.toString();
    }



    private String nameOf(String actorId) {
        if (actorId == null) return "";
        return actorReader.find(actorId).map(ActorView::name).orElse(actorId);
    }

    private String locationText(SaveState st, SaveStateData data) {
        String locName = data.location();
        if (locName != null) return locName;
        String locationId = String.valueOf(st.getLocationId());
        return actorReader.find(locationId).map(ActorView::name).orElse(locationId);
    }

}
