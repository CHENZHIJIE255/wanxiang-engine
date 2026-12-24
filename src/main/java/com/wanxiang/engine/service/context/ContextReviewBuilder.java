package com.wanxiang.engine.service.context;

import com.wanxiang.engine.domain.actor.Actor;

import com.wanxiang.engine.domain.state.SaveState;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanxiang.engine.domain.shared.*;
import com.wanxiang.engine.domain.arc.ArcNode;
import com.wanxiang.engine.service.store.ArcStore;
import com.wanxiang.engine.service.PartyStateService;
import com.wanxiang.engine.service.knowledge.KnowledgeService;
import com.wanxiang.engine.service.prompt.PromptLabels;
import com.wanxiang.engine.service.read.ActorReader;
import com.wanxiang.engine.service.read.ActorView;
import com.wanxiang.engine.service.state.SaveStateData;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 审校阶段上下文：完整审校、知识边界审校、叙事审校输入。 */
@Service
@RequiredArgsConstructor
public class ContextReviewBuilder {

    private final ArcStore arcStore;
    private final ActorReader actorReader;
    private final ObjectMapper om;
    private final PartyStateService partyStateService;
    private final ContextBlockBuilder blockBuilder;

    /** 给审校员的输入：GM 输出、玩家输入、记录员 deltas、审查前状态、角色名单、未解锁事实、上一段叙事 */
    public String buildReviewInput(SaveState st, String narration, JsonNode options, JsonNode deltas, String playerInput, JsonNode facts) throws Exception {
        SaveStateData data = SaveStateData.of(st);
        String protagonist = blockBuilder.nameOf(st.getPlayerId());
        String arcId = data.activeArc();
        int ord = data.nodeOrd();
        List<ArcNode> nodes = arcStore.findNodesByArcIdOrderByOrdAsc(arcId);
        StringBuilder sb = new StringBuilder();
        sb.append(PromptLabels.get("context_builder.008")).append(protagonist).append(PromptLabels.get("context_builder.041")).append(playerInput).append("\n");
        sb.append(PromptLabels.get("context_builder.073")).append(narration).append(PromptLabels.get("context_builder.074"));
        if (options != null && options.isArray()) {
            int i = 1;
            for (JsonNode o : options) sb.append("  ").append(i++).append(". [").append(o.path("kind").asText("")).append("] ").append(o.path("text").asText("")).append("\n");
        }
        if (facts != null && facts.isArray()) {
            // 审校输入用紧凑 JSON，避免缩进空白挤占上下文
            sb.append(PromptLabels.get("context_builder.075")).append(om.writeValueAsString(facts)).append("\n");
        }
        sb.append(PromptLabels.get("context_builder.076")).append(deltas == null ? PromptLabels.get("context_builder.077") : deltas.toString()).append("\n");

        sb.append(PromptLabels.get("context_builder.078"));
        String locName = data.location();
        String locText = locName != null ? locName
                : actorReader.find(String.valueOf(st.getLocationId())).map(ActorView::name).orElse(String.valueOf(st.getLocationId()));
        sb.append(PromptLabels.get("context_builder.079")).append(st.getDay()).append(PromptLabels.get("context_builder.002")).append(String.format("%02d:%02d", st.getHour(), st.getMinute()))
          .append(PromptLabels.get("context_builder.080")).append(locText).append("\n");
        if (ord < nodes.size()) {
            Object goal = nodes.get(ord).getTrigger() == null ? null : nodes.get(ord).getTrigger().get("goal");
            sb.append(PromptLabels.get("context_builder.081")).append(nodes.get(ord).getId()).append(PromptLabels.get("context_builder.082")).append(ord + 1).append("/").append(nodes.size()).append(PromptLabels.get("context_builder.005"));
            if (goal != null) sb.append(PromptLabels.get("context_builder.083")).append(goal);
            sb.append("\n");
        }
        String last = data.lastScene();
        if (!last.isBlank()) sb.append(PromptLabels.get("context_builder.084")).append(last.length() > 300 ? last.substring(0, 300) : last).append("\n");

        // 审校看到的是本回合 deltas 叠加后的生效状态（而不是回合前旧状态）
        Map<String, Object> effectiveStatus = blockBuilder.effectiveNpcStatus(st, deltas);
        sb.append(PromptLabels.get("context_builder.085"));
        for (ActorView a : actorReader.allIndividuals()) {
            if (a.kind() != ActorKind.INDIVIDUAL) continue;
            sb.append("- ").append(a.name()).append(PromptLabels.get("context_builder.056"));
            List<String> aliases = a.aliases();
            if (!aliases.isEmpty()) sb.append(String.join(PromptLabels.get("context_builder.022"), aliases));
            else sb.append("-");
            Object stv = effectiveStatus.get(a.name());
            sb.append(PromptLabels.get("context_builder.056")).append(stv == null ? (a.control() == Control.PLAYER ? PromptLabels.get("context_builder.086") : "free") : stv).append("\n");
        }
        sb.append(blockBuilder.playerCardBlock(st));
        sb.append(blockBuilder.customPlayerNote(st));
        // 审校需要知道谁随行、谁不在身边（R13）
        sb.append(blockBuilder.teamBlock(st, true, partyStateService.mergedPartyStatus(st, deltas == null ? null : deltas.path("party_status"))));
        sb.append(blockBuilder.transientTemplateBlock());
        sb.append(blockBuilder.threatBlock(st, effectiveStatus));
        sb.append(blockBuilder.intentBlock(st));
        sb.append(blockBuilder.knowledgeBlock(st));
        List<Map<String, Object>> inventory = data.inventory();
        if (!inventory.isEmpty()) {
            List<String> parts = new java.util.ArrayList<>();
            for (Map<String, Object> item : inventory) parts.add(item.get("name") + PromptLabels.get("context_builder.020") + item.get("count"));
            sb.append(PromptLabels.get("context_builder.008")).append(protagonist).append(PromptLabels.get("context_builder.057")).append(String.join(PromptLabels.get("context_builder.022"), parts)).append("\n");
        }
        List<String> factsList = data.facts();
        if (!factsList.isEmpty()) {
            List<String> active = blockBuilder.activeDynamicFacts(factsList);
            if (!active.isEmpty()) {
                sb.append(PromptLabels.get("context_builder.087"));
                int from = Math.max(0, active.size() - 20);
                for (int i = from; i < active.size(); i++) sb.append("- ").append(active.get(i)).append("\n");
            }
        }

        // 未解锁事实：不得泄露
        String locked = blockBuilder.lockedFactsBlock(st);
        if (!locked.isEmpty()) sb.append(PromptLabels.get("context_builder.088")).append(locked);
        return sb.toString();
    }

    /**
     * 知识边界审校输入：只给角色台词/动作、事实感知字段、未解锁事实与相关角色的知识切片，
     * 不混入叙事可玩性所需的敌方动向、模板、意图等文本，降低审校注意力负担。
     */
    public String buildKnowledgeReviewInput(SaveState st, String narration, JsonNode options, JsonNode deltas,
                                            String playerInput, JsonNode facts) throws Exception {
        String protagonist = blockBuilder.nameOf(st.getPlayerId());
        StringBuilder sb = new StringBuilder();
        appendReviewActionAndGmOutput(sb, protagonist, playerInput, narration, options);
        sb.append(PromptLabels.get("context_builder.075"))
                .append(facts == null ? "[]" : om.writeValueAsString(facts)).append("\n");
        sb.append(PromptLabels.get("review_context.001"));
        String agentLines = slimAgentAudit(deltas);
        if (agentLines.isEmpty()) sb.append(PromptLabels.get("review_context.002"));
        else sb.append(agentLines).append("\n");
        String locked = blockBuilder.lockedFactsBlock(st);
        if (!locked.isEmpty()) sb.append(PromptLabels.get("context_builder.088")).append(locked);
        Set<String> relevant = relevantReviewActorIds(st, facts, narration, options, deltas);
        sb.append(blockBuilder.knowledgeBlock(st, relevant));
        return sb.toString();
    }

    /**
     * 叙事与可玩性审校输入：包含叙事、选项、事实清单、精简 deltas 与状态/队伍/敌方/意图/目标上下文；
     * 不混入角色知识库与 Agent 内部关系/私聊/记忆更新（由知识审校小组负责）。
     */
    public String buildNarrativeReviewInput(SaveState st, String narration, JsonNode options, JsonNode deltas,
                                            String playerInput, JsonNode facts) throws Exception {
        SaveStateData data = SaveStateData.of(st);
        String protagonist = blockBuilder.nameOf(st.getPlayerId());
        String arcId = data.activeArc();
        int ord = data.nodeOrd();
        List<ArcNode> nodes = arcStore.findNodesByArcIdOrderByOrdAsc(arcId);
        StringBuilder sb = new StringBuilder();
        appendReviewActionAndGmOutput(sb, protagonist, playerInput, narration, options);
        if (facts != null && facts.isArray()) {
            ActorView narrativePlayer = st.getPlayerId() == null ? null : actorReader.find(st.getPlayerId()).orElse(null);
            com.fasterxml.jackson.databind.node.ArrayNode narrativeFacts = om.createArrayNode();
            for (JsonNode f : facts) {
                if (f == null) continue;
                // 叙事审校只看叙事层可见的事实；hidden 事实的泄密由知识审校小组负责
                if (narrativePlayer != null && !KnowledgeService.perceivesFactView(narrativePlayer, f)) continue;
                if (f.isObject()) {
                    com.fasterxml.jackson.databind.node.ObjectNode copy = ((com.fasterxml.jackson.databind.node.ObjectNode) f).deepCopy();
                    copy.remove("perceived_by");
                    narrativeFacts.add(copy);
                } else {
                    narrativeFacts.add(f.deepCopy());
                }
            }
            sb.append(PromptLabels.get("context_builder.075")).append(om.writeValueAsString(narrativeFacts)).append("\n");
        }
        sb.append(PromptLabels.get("context_builder.076")).append(narrativeReviewDeltas(deltas)).append("\n");

        sb.append(PromptLabels.get("context_builder.078"));
        String locName = data.location();
        String locText = locName != null ? locName
                : actorReader.find(String.valueOf(st.getLocationId())).map(ActorView::name).orElse(String.valueOf(st.getLocationId()));
        sb.append(PromptLabels.get("context_builder.079")).append(st.getDay()).append(PromptLabels.get("context_builder.002")).append(String.format("%02d:%02d", st.getHour(), st.getMinute()))
          .append(PromptLabels.get("context_builder.080")).append(locText).append("\n");
        if (ord < nodes.size()) {
            Object goal = nodes.get(ord).getTrigger() == null ? null : nodes.get(ord).getTrigger().get("goal");
            sb.append(PromptLabels.get("context_builder.081")).append(nodes.get(ord).getId()).append(PromptLabels.get("context_builder.082")).append(ord + 1).append("/").append(nodes.size()).append(PromptLabels.get("context_builder.005"));
            if (goal != null) sb.append(PromptLabels.get("context_builder.083")).append(goal);
            sb.append("\n");
        }
        String last = data.lastScene();
        if (!last.isBlank()) sb.append(PromptLabels.get("context_builder.084")).append(last.length() > 300 ? last.substring(0, 300) : last).append("\n");

        Map<String, Object> effectiveStatus = blockBuilder.effectiveNpcStatus(st, deltas);
        sb.append(PromptLabels.get("context_builder.085"));
        for (ActorView a : actorReader.allIndividuals()) {
            if (a.kind() != ActorKind.INDIVIDUAL) continue;
            sb.append("- ").append(a.name()).append(PromptLabels.get("context_builder.056"));
            List<String> aliases = a.aliases();
            if (!aliases.isEmpty()) sb.append(String.join(PromptLabels.get("context_builder.022"), aliases));
            else sb.append("-");
            Object stv = effectiveStatus.get(a.name());
            sb.append(PromptLabels.get("context_builder.056")).append(stv == null ? (a.control() == Control.PLAYER ? PromptLabels.get("context_builder.086") : "free") : stv).append("\n");
        }
        sb.append(blockBuilder.playerCardBlock(st));
        sb.append(blockBuilder.customPlayerNote(st));
        sb.append(blockBuilder.teamBlock(st, true, partyStateService.mergedPartyStatus(st, deltas == null ? null : deltas.path("party_status"))));
        sb.append(blockBuilder.transientTemplateBlock());
        sb.append(blockBuilder.threatBlock(st, effectiveStatus));
        sb.append(blockBuilder.intentBlock(st));
        List<Map<String, Object>> inventory = data.inventory();
        if (!inventory.isEmpty()) {
            List<String> parts = new java.util.ArrayList<>();
            for (Map<String, Object> item : inventory) parts.add(item.get("name") + PromptLabels.get("context_builder.020") + item.get("count"));
            sb.append(PromptLabels.get("context_builder.008")).append(protagonist).append(PromptLabels.get("context_builder.057")).append(String.join(PromptLabels.get("context_builder.022"), parts)).append("\n");
        }
        List<String> factsList = data.facts();
        if (!factsList.isEmpty()) {
            List<String> active = blockBuilder.activeDynamicFacts(factsList);
            if (!active.isEmpty()) {
                sb.append(PromptLabels.get("context_builder.087"));
                int from = Math.max(0, active.size() - 20);
                for (int i = from; i < active.size(); i++) sb.append("- ").append(active.get(i)).append("\n");
            }
        }
        return sb.toString();
    }

    private void appendReviewActionAndGmOutput(StringBuilder sb, String protagonist, String playerInput,
                                               String narration, JsonNode options) {
        sb.append(PromptLabels.get("context_builder.008")).append(protagonist).append(PromptLabels.get("context_builder.041"))
                .append(playerInput == null ? "" : playerInput).append("\n");
        sb.append(PromptLabels.get("context_builder.073")).append(narration == null ? "" : narration)
                .append(PromptLabels.get("context_builder.074"));
        if (options != null && options.isArray()) {
            int i = 1;
            for (JsonNode o : options) sb.append("  ").append(i++).append(". [").append(o.path("kind").asText("")).append("] ").append(o.path("text").asText("")).append("\n");
        }
    }

    /** 审校知识小组只保留角色 Agent 的对外台词/动作，不再重复内部关系、私聊与记忆更新 */
    private String slimAgentAudit(JsonNode deltas) throws Exception {
        if (deltas == null || !deltas.path("_agent_audit").isArray()) return "";
        com.fasterxml.jackson.databind.node.ArrayNode arr = om.createArrayNode();
        for (JsonNode a : deltas.path("_agent_audit")) {
            if (a == null || !a.isObject()) continue;
            com.fasterxml.jackson.databind.node.ObjectNode slim = om.createObjectNode();
            if (a.hasNonNull("name")) slim.put("name", a.get("name").asText(""));
            if (a.hasNonNull("speech")) slim.put("speech", a.get("speech").asText(""));
            if (a.hasNonNull("action")) slim.put("action", a.get("action").asText(""));
            if (slim.has("speech") || slim.has("action")) arr.add(slim);
        }
        return arr.isEmpty() ? "" : om.writeValueAsString(arr);
    }

    /** 叙事审校只保留叙事/状态相关 deltas；知识、记忆和内部审计字段由知识小组或引擎处理 */
    private com.fasterxml.jackson.databind.node.ObjectNode narrativeReviewDeltas(JsonNode deltas) {
        com.fasterxml.jackson.databind.node.ObjectNode out = om.createObjectNode();
        if (deltas == null || !deltas.isObject()) return out;
        deltas.fields().forEachRemaining(e -> {
            String key = e.getKey();
            if ("_agent_audit".equals(key) || "memory_notes".equals(key) || "belief_updates".equals(key)) return;
            JsonNode v = e.getValue();
            if (v == null || v.isNull()
                    || (v.isTextual() && v.asText().isBlank())
                    || (v.isArray() && v.isEmpty())
                    || (v.isObject() && v.isEmpty())) return;
            if ("advance".equals(key) && !v.asBoolean(false)) return;
            out.set(key, v.deepCopy());
        });
        return out;
    }

    /** 知识审校只带本回合涉及的 AI 角色知识：事实参与者/感知者、Agent 发言者、文本提到的角色与在场队友 */
    private Set<String> relevantReviewActorIds(SaveState st, JsonNode facts, String narration,
                                               JsonNode options, JsonNode deltas) {
        Set<String> ids = new LinkedHashSet<>();
        if (facts != null && facts.isArray()) {
            for (JsonNode f : facts) {
                if (f == null || !f.isObject()) continue;
                addActorRef(ids, f.path("actor").asText(""));
                for (JsonNode p : f.path("perceived_by")) addActorRef(ids, p.asText(""));
            }
        }
        if (deltas != null && deltas.isObject()) {
            for (JsonNode a : deltas.path("_agent_audit")) {
                if (a == null || !a.isObject()) continue;
                addActorRef(ids, a.path("actor").asText(""));
                addActorRef(ids, a.path("name").asText(""));
            }
            for (JsonNode ne : deltas.path("newEvents")) {
                for (JsonNode w : ne.path("witnessed_by")) addActorRef(ids, w.asText(""));
            }
        }
        String text = (narration == null ? "" : narration) + "\n" + (options == null ? "" : options.toString());
        Map<String, Object> pst = st == null ? Map.of() : SaveStateData.of(st).partyStatus();
        for (ActorView a : actorReader.allIndividuals()) {
            if (a.kind() != ActorKind.INDIVIDUAL || a.control() == Control.PLAYER) continue;
            boolean relevant = ids.contains(a.id());
            if (!relevant && a.name() != null && !a.name().isBlank() && text.contains(a.name())) relevant = true;
            if (!relevant) {
                for (String alias : a.aliases()) {
                    if (!alias.isBlank() && text.contains(alias)) {
                        relevant = true;
                        break;
                    }
                }
            }
            if (!relevant && pst.get(a.name()) instanceof Map<?, ?> state
                    && "with".equals(String.valueOf(state.get("mode")))) relevant = true;
            if (relevant) ids.add(a.id());
        }
        return ids;
    }

    private void addActorRef(Set<String> ids, String raw) {
        if (raw == null || raw.isBlank()) return;
        String key = raw.trim();
        ActorView a = actorReader.find(key).orElse(null);
        if (a != null && a.kind() == ActorKind.INDIVIDUAL) ids.add(a.id());
        else if (key.startsWith("c_")) ids.add(key);
    }
}
