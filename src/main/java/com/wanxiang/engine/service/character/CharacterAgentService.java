package com.wanxiang.engine.service.character;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.wanxiang.engine.ai.LlmRuntimeConfig;
import com.wanxiang.engine.ai.TokenCounter;
import com.wanxiang.engine.domain.actor.Actor;
import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.service.store.ActorStore;
import com.wanxiang.engine.service.WanxiangTaskExecutor;
import com.wanxiang.engine.service.LlmGateway;
import com.wanxiang.engine.service.MemoryPrefetchService;
import com.wanxiang.engine.service.knowledge.KnowledgeService;
import com.wanxiang.engine.service.knowledge.KnowledgeValidator;
import com.wanxiang.engine.service.prompt.PromptAuditService;
import com.wanxiang.engine.service.scenario.ScenarioPromptService;
import com.wanxiang.engine.service.secret.SecretAccessAudit;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * 角色 Agent 阶段编排器：
 * CharacterAgentSelector（选角）→ 视图/生成前硬拦截 → 并行调用 LLM → AgentResponseParser →
 * AgentOutputGate（硬校验 + 同回合临时可引用）→ 合并 facts/memory；
 * 落库由 CharacterRelationApplier 在 applyTurn 事务内完成。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CharacterAgentService {

    private final LlmGateway llm;
    private final PromptAuditService promptAuditService;
    private final ObjectMapper om;
    private final ScenarioPromptService scenarioPromptService;
    private final CharacterViewBuilder viewBuilder;
    private final CharacterInputBuilder inputBuilder;
    private final KnowledgeService knowledgeService;
    private final KnowledgeValidator knowledgeValidator;
    private final ActorStore actorStore;
    private final CharacterAgentSelector selector;
    private final AgentResponseParser responseParser;
    private final AgentOutputGate outputGate;
    private final CharacterRelationApplier relationApplier;
    private final SecretAccessAudit accessAudit;
    private final LlmRuntimeConfig llmRuntimeConfig;
    private final MemoryPrefetchService memoryPrefetchService;
    private final WanxiangTaskExecutor taskExecutor;

    @Value("${wanxiang.agent.max-actors:3}")
    private int maxActors;

    /** 角色 Agent 单次上下文 token 预算（jtokkit CL100K_BASE 估算）；超限时压缩历史档案块 */
    @Value("${wanxiang.context.character-max-tokens:6500}")
    private int maxCharacterContextTokens;

    public record AgentContribution(String actorId, String actorName, String speech, String action,
                                    String intent, String emotion, String memoryNote,
                                    List<Map<String, Object>> relations, boolean agendaAdvance,
                                    List<String> grantedSecrets,
                                    List<Map<String, Object>> influenceProposals,
                                    List<Map<String, Object>> goalUpdates,
                                    List<Map<String, Object>> privateMessages) {
        public AgentContribution(String actorId, String actorName, String speech, String action,
                                 String intent, String emotion, String memoryNote,
                                 List<Map<String, Object>> relations, boolean agendaAdvance,
                                 List<String> grantedSecrets) {
            this(actorId, actorName, speech, action, intent, emotion, memoryNote, relations, agendaAdvance,
                    grantedSecrets, List.of(), List.of(), List.of());
        }

        public AgentContribution(String actorId, String actorName, String speech, String action,
                                 String intent, String emotion, String memoryNote,
                                 List<Map<String, Object>> relations, boolean agendaAdvance,
                                 List<String> grantedSecrets,
                                 List<Map<String, Object>> influenceProposals,
                                 List<Map<String, Object>> goalUpdates) {
            this(actorId, actorName, speech, action, intent, emotion, memoryNote, relations, agendaAdvance,
                    grantedSecrets, influenceProposals, goalUpdates, List.of());
        }
    }

    public record AgentStageResult(JsonNode facts, List<AgentContribution> contributions,
                                   Map<String, Object> memoryNotes, List<String> selectedActors) {}

    public List<String> selectActors(SaveState st, JsonNode factRoot, JsonNode facts, String input) {
        return selector.selectActors(st, factRoot, facts, input);
    }

    /**
     * 执行角色 Agent 阶段（事务外，模型调用可并行）。
     * 每个角色只拿到自己的事实/知识切片；生成前检查 prompt 无越权秘密；
     * 输出经 AgentOutputGate 硬校验后合并为 facts + 认知变化。
     */
    public AgentStageResult runAgents(SaveState st, String playerInput, JsonNode baseFacts, JsonNode factRoot) {
        return runAgents(st, playerInput, baseFacts, factRoot, null);
    }

    /** 带可选记忆预取计划的角色阶段；命中预取切片直接复用，未命中角色按需查库。 */
    public AgentStageResult runAgents(SaveState st, String playerInput, JsonNode baseFacts, JsonNode factRoot,
                                      MemoryPrefetchService.PrefetchPlan prefetchPlan) {
        ArrayNode mergedFacts = om.createArrayNode();
        if (baseFacts != null && baseFacts.isArray()) for (JsonNode f : baseFacts) mergedFacts.add(f.deepCopy());
        Map<String, Object> memoryNotes = new LinkedHashMap<>();
        List<String> selected = selector.selectActors(st, factRoot, baseFacts, playerInput);
        if (selected.isEmpty()) return new AgentStageResult(mergedFacts, List.of(), memoryNotes, List.of());
        String basePrompt = new String(readPrompt(), StandardCharsets.UTF_8);
        Actor playerActor = st.getPlayerId() == null ? null : actorStore.findById(st.getPlayerId()).orElse(null);

        List<Actor> actors = new ArrayList<>();
        List<String> systems = new ArrayList<>();
        List<String> userInputs = new ArrayList<>();
        int prefetchHits = 0;
        for (String id : selected) {
            Actor a = actorStore.findById(id).orElse(null);
            if (a == null) continue;
            String protagonistForObserver = playerActor == null ? "" : knowledgeService.displayNameFor(a.getId(), playerActor);
            String system = scenarioPromptService.append("character_agent", basePrompt, protagonistForObserver);
            boolean prefetchHit = prefetchPlan != null && prefetchPlan.slices().containsKey(a.getId());
            if (prefetchHit) prefetchHits++;
            CharacterMemorySlice memorySlice = memoryPrefetchService.resolve(prefetchPlan, st, a, playerInput);
            Map<String, Object> view = viewBuilder.buildView(st, a, baseFacts, true, memorySlice);
            String userInput = inputBuilder.buildInput(st, a, view, playerInput, baseFacts);
            int promptTokens = TokenCounter.count(system + "\n" + userInput);
            int budgetTokens = llmRuntimeConfig == null ? maxCharacterContextTokens : llmRuntimeConfig.current().getCharacterMaxTokens();
            if (budgetTokens > 0 && promptTokens > budgetTokens) {
                Map<String, Object> compact = viewBuilder.compactView(view);
                String compactInput = inputBuilder.buildInput(st, a, compact, playerInput, baseFacts);
                int compactTokens = TokenCounter.count(system + "\n" + compactInput);
                if (compactTokens < promptTokens) {
                    log.info("角色 Agent 上下文超预算（{}）：{} -> {} tokens（上限 {}）",
                            a.getName(), promptTokens, compactTokens, budgetTokens);
                    userInput = compactInput;
                } else {
                    log.warn("角色 Agent 上下文超预算但压缩无效（{}）：{} tokens（上限 {}）",
                            a.getName(), promptTokens, budgetTokens);
                }
            }
            // 生成前硬拦截：prompt 里若仍混入该角色无权知道的秘密关键词/真名/未解锁事实，直接跳过调用
            List<String> promptLeaks = knowledgeValidator.checkPromptLeak(st, a, userInput, Set.of());
            if (!promptLeaks.isEmpty()) {
                log.warn("角色 Agent 生成前硬拦截（{} {}）：跳过调用；{}", a.getName(), a.getId(), String.join("；", promptLeaks));
                promptAuditService.recordBlocked(st, agentStage(a), system, userInput, String.join("；", promptLeaks));
                continue;
            }
            accessAudit.recordPromptAccess(st, a, view);
            actors.add(a);
            systems.add(system);
            userInputs.add(userInput);
        }
        if (actors.isEmpty()) return new AgentStageResult(mergedFacts, List.of(), memoryNotes, List.of());
        log.info("角色记忆切片：预取命中 {}/{} 个角色", prefetchHits, actors.size());

        List<String> raws = callParallel(st, actors, systems, userInputs);
        List<AgentContribution> parsed = new ArrayList<>();
        for (int i = 0; i < actors.size(); i++) {
            Actor a = actors.get(i);
            String raw = raws.get(i);
            if (raw == null) continue;
            AgentContribution c = responseParser.parse(a, raw);
            if (c != null) parsed.add(c);
        }

        List<AgentContribution> accepted = outputGate.validate(st, parsed, baseFacts, playerInput);

        for (AgentContribution c : accepted) {
            Actor actor = actorStore.findById(c.actorId()).orElse(null);
            if (actor == null) continue;
            if ((c.speech() != null && !c.speech().isBlank()) || (c.action() != null && !c.action().isBlank())) {
                mergedFacts.add(agentFact(st, actor, c));
            }
            if (c.memoryNote() != null && !c.memoryNote().isBlank()) {
                Map<String, Object> note = new LinkedHashMap<>();
                note.put("note", c.memoryNote());
                note.put("emotion", c.emotion() == null || c.emotion().isBlank() ? "平静" : c.emotion());
                note.put("salience", 0.65);
                memoryNotes.put(actor.getName(), note);
            }
        }
        if (!accepted.isEmpty()) {
            log.info("角色 Agent 完成：{} 个角色，{} 条认知变化",
                    accepted.size(), accepted.stream().mapToInt(x -> x.relations().size()).sum());
        }
        return new AgentStageResult(mergedFacts, accepted, memoryNotes, selected);
    }

    public int applyRelations(SaveState st, List<AgentContribution> contributions, List<String> eventIds,
                              String evidence, int turn) {
        return relationApplier.applyRelations(st, contributions, eventIds, evidence, turn);
    }

    public ArrayNode auditJson(List<AgentContribution> contributions) {
        ArrayNode arr = om.createArrayNode();
        if (contributions == null) return arr;
        for (AgentContribution c : contributions) {
            ObjectNode n = arr.addObject();
            n.put("actor", c.actorId());
            n.put("name", c.actorName());
            if (c.speech() != null) n.put("speech", c.speech());
            if (c.action() != null) n.put("action", c.action());
            if (c.memoryNote() != null) n.put("memoryNote", c.memoryNote());
            if (c.agendaAdvance()) n.put("agendaAdvance", true);
            if (!c.relations().isEmpty()) n.set("relations", om.valueToTree(c.relations()));
            if (c.influenceProposals() != null && !c.influenceProposals().isEmpty()) {
                n.set("influenceProposals", om.valueToTree(c.influenceProposals()));
            }
            if (c.goalUpdates() != null && !c.goalUpdates().isEmpty()) {
                n.set("goalUpdates", om.valueToTree(c.goalUpdates()));
            }
            if (c.privateMessages() != null && !c.privateMessages().isEmpty()) {
                n.set("privateMessages", om.valueToTree(c.privateMessages()));
            }
        }
        return arr;
    }

    /** 把角色 Agent 的 speech/action 变成一条合并进事实清单的 fact（玩家未知角色只给 observable 的 player_sees） */
    private JsonNode agentFact(SaveState st, Actor actor, AgentContribution c) {
        boolean known = knowledgeService.knownToPlayer(actor, st);
        ObjectNode f = om.createObjectNode();
        f.put("actor", actor.getId());
        f.put("name", actor.getName());
        if (known) {
            f.put("did", c.action() == null ? "开口回应" : c.action());
            f.put("result", c.speech() == null ? "" : c.speech());
            f.put("visible", "full");
            f.put("player_sees", "");
        } else {
            String display = String.valueOf(knowledgeService.publicInfo(actor).getOrDefault("publicName", actor.getName()));
            f.put("did", c.action() == null ? "" : c.action());
            f.put("result", c.speech() == null ? "" : c.speech());
            f.put("visible", "partial");
            StringBuilder sees = new StringBuilder(display);
            if (c.action() != null && !c.action().isBlank()) sees.append("：").append(c.action());
            if (c.speech() != null && !c.speech().isBlank()) sees.append("说：“").append(c.speech()).append("”");
            f.put("player_sees", sees.toString());
        }
        ArrayNode perceived = f.putArray("perceived_by");
        perceived.add(actor.getId());
        if (st.getPlayerId() != null && !st.getPlayerId().equals(actor.getId())) perceived.add(st.getPlayerId());
        return f;
    }

    private byte[] readPrompt() {
        return scenarioPromptService.loadPrompt("character_agent.txt").getBytes(StandardCharsets.UTF_8);
    }

    private static String agentStage(Actor actor) {
        return "character_agent:" + actor.getId() + ":" + actor.getName();
    }

    /** 并行调用角色 Agent；失败的角色返回 null（不阻断回合） */
    private List<String> callParallel(SaveState st, List<Actor> actors, List<String> systems, List<String> inputs) {
        List<String> out = new ArrayList<>();
        if (inputs.size() == 1) {
            try { out.add(llm.chat(st, agentStage(actors.get(0)), systems.get(0), inputs.get(0))); } catch (Exception e) {
                log.warn("角色 Agent 调用失败：{}", e.getMessage());
                out.add(null);
            }
            return out;
        }
        try {
            List<Callable<String>> tasks = new ArrayList<>();
            for (int i = 0; i < inputs.size(); i++) {
                final int idx = i;
                tasks.add(() -> llm.chat(st, agentStage(actors.get(idx)), systems.get(idx), inputs.get(idx)));
            }
            List<Future<String>> futures = taskExecutor.executor().invokeAll(tasks);
            for (Future<String> f : futures) {
                try { out.add(f.get()); } catch (Exception e) { log.warn("角色 Agent 失败：{}", e.getMessage()); out.add(null); }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            while (out.size() < inputs.size()) out.add(null);
        }
        return out;
    }
}
