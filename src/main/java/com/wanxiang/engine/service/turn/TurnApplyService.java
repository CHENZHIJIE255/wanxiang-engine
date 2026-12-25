package com.wanxiang.engine.service.turn;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanxiang.engine.domain.actor.Actor;
import com.wanxiang.engine.domain.state.GameSessionState;
import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.service.ClockService;
import com.wanxiang.engine.service.ScheduledEventService;
import com.wanxiang.engine.service.StallGuardService;
import com.wanxiang.engine.service.state.SaveStateData;
import com.wanxiang.engine.service.store.SaveStateStore;
import com.wanxiang.engine.service.state.SaveStateSchema;
import com.wanxiang.engine.service.character.CharacterViewBuilder;
import com.wanxiang.engine.service.prompt.PromptLabels;
import com.wanxiang.engine.domain.agent.AgentContribution;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 回合状态落库编排：时间/日程、事件记忆、社交/秘密/世界/主线分阶段应用并保存。 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TurnApplyService {

    private final SaveStateStore saveStateStore;
    private final ClockService clock;
    private final ScheduledEventService scheduledEventService;
    private final TurnStateApplier turnStateApplier;
    private final TurnSocialApplier turnSocialApplier;
    private final TurnSecretApplier turnSecretApplier;
    private final TurnWorldApplier turnWorldApplier;
    private final TurnArcApplier turnArcApplier;
    private final CharacterViewBuilder characterViewBuilder;
    private final StallGuardService stallGuardService;
    private final ObjectMapper om;

    TurnApplied apply(TurnCommit commit) {
        if (commit == null) throw new IllegalArgumentException("Turn commit is required");
        SaveState st = saveStateStore.find(TurnPipeline.SLOT).orElseThrow(() -> new IllegalStateException("No save found; start or import a scenario first"));
        SaveStateSchema.normalize(st);
        SaveStateData data = SaveStateData.of(st);
        GameSessionState session = data.gameSession();
        if (session.mode() != commit.mode()) {
            throw new IllegalStateException("Game mode mismatch: commit=" + commit.mode() + ", save=" + session.mode());
        }
        if (session.modeEpoch() != commit.expectedModeEpoch()) {
            throw new IllegalStateException("Stale loop commit: expectedModeEpoch=" + commit.expectedModeEpoch()
                    + ", currentModeEpoch=" + session.modeEpoch());
        }
        if (!java.util.Objects.equals(session.activeLoopId(), commit.activeLoopId())) {
            throw new IllegalStateException("Stale loop commit: activeLoopId mismatch");
        }
        if (data.turnNo() != commit.expectedTurnNo()) {
            throw new IllegalStateException("Stale turn commit: expectedTurnNo=" + commit.expectedTurnNo()
                    + ", currentTurnNo=" + data.turnNo());
        }
        if (data.ending() != null) throw new IllegalStateException("The game has already ended");
        String input = commit.input();
        TurnDraft d = commit.draft();
        turnWorldApplier.sanitizeNpcStatus(st);
        data.clearTurnNotices();
        // 本回合在场/正在互动的角色：不在场名单里的角色才推进自己的幕后主线
        Set<String> engagedActorIds = new LinkedHashSet<>(characterViewBuilder.onSceneActorIds(st));
        if (d.agentContributions() != null) {
            for (AgentContribution c : d.agentContributions()) engagedActorIds.add(c.actorId());
        }
        JsonNode deltas = d.deltas();
        JsonNode facts = d.facts();
        String narration = d.narration();
        String evidence = buildEvidenceText(narration, facts, deltas);

        // 1) 时间推进
        int minutes = TurnDeltas.parseMinutes(deltas.path("time").asText("+10m"));
        clock.advance(st, minutes);

        // 1.5) 定时事件：先登记本回合新增日程，再触发静态时间锚点与到期动态事件
        int scheduledAdded = scheduledEventService.scheduleFromDeltas(st, deltas, data.turnNo() + 1);
        if (scheduledAdded > 0) log.info(PromptLabels.get("turn_pipeline.045"), scheduledAdded);
        List<String> eventIds = new ArrayList<>();
        List<Map<String, Object>> scheduledFired = scheduledEventService.processDue(st, eventIds, data.turnNo() + 1);
        if (!scheduledFired.isEmpty()) log.info(PromptLabels.get("turn_pipeline.046"), scheduledFired.size());

        // 2) 事件 + 目击者 + 记忆（支持 memory_notes 主观版本）
        String firstSummary = turnStateApplier.recordEventsAndMemories(st, deltas, eventIds);

        // 2.05) 角色 Agent 认知变化：关系、目标、私聊
        turnSocialApplier.applyAgentOutputs(st, d, eventIds, (input == null ? "" : input) + " " + evidence);
        // 2.06) 秘密暴露、未证实指控、临场授权知识日志
        turnSecretApplier.apply(st, d);
        // 2.08) 不在场角色自主推进自己的主线（数据来自各角色 agenda）
        turnSocialApplier.advanceOffscreenAgenda(st, d, minutes, engagedActorIds);
        // 2.1-2.5) 好感、动态事实/物品/flags、NPC/队伍状态、位置与支线
        turnWorldApplier.apply(st, input, narration, facts, deltas, firstSummary, evidence);
        // 3) 节点推进 / 结局判定 / 线索解锁 / 反派推进
        String ending = turnArcApplier.advanceArcAndThreats(st, deltas, evidence, minutes);

        // 4) 回合数 + 页面可恢复的本回合叙事/选项/近期对话 + 存盘
        int nextTurn = data.turnNo() + 1;
        data.turnNo(nextTurn);
        recordRecentTurn(st, input, narration, d.optionsNode(), nextTurn, ending);
        stallGuardService.recordTurn(st, input, narration, facts, deltas);
        saveStateStore.save(st);
        return new TurnApplied(data.turnNo(), st.getDay(), st.getHour(), st.getMinute(),
                data.nodeOrd(), ending, eventIds, scheduledFired);
    }

    private static final int MAX_RECENT_TURNS = 20;

    /** 记录页面恢复所需的本回合完整叙事、选项与近期对话（不参与 GM 上下文，只用于刷新/切换后还原页面） */
    private void recordRecentTurn(SaveState st, String input, String narration, JsonNode optionsNode,
                                  int turnNo, String ending) {
        List<Map<String, Object>> options = new ArrayList<>();
        if (optionsNode != null && optionsNode.isArray()) {
            for (JsonNode o : optionsNode) {
                if (!o.isObject()) continue;
                Map<String, Object> item = new LinkedHashMap<>();
                o.fields().forEachRemaining(e -> {
                    if (e.getValue().isTextual()) item.put(e.getKey(), e.getValue().asText());
                    else item.put(e.getKey(), om.convertValue(e.getValue(), Object.class));
                });
                options.add(item);
            }
        }
        SaveStateData data = SaveStateData.of(st);
        data.lastNarration(narration == null ? "" : narration);
        data.lastOptions(options);

        List<Map<String, Object>> history = data.recentTurns();
        Map<String, Object> entry = new LinkedHashMap<>();
        entry.put("turnNo", turnNo);
        entry.put("day", st.getDay());
        entry.put("hour", st.getHour());
        entry.put("minute", st.getMinute());
        String in = input == null ? "" : input;
        entry.put("input", in.length() > 2000 ? in.substring(0, 2000) : in);
        entry.put("narration", narration == null ? "" : narration);
        entry.put("options", options);
        entry.put("ending", ending);
        history.add(entry);
        while (history.size() > MAX_RECENT_TURNS) history.remove(0);
        data.recentTurns(history);
    }

    private static String buildEvidenceText(String narration, JsonNode facts, JsonNode deltas) {
        StringBuilder sb = new StringBuilder(narration == null ? "" : narration).append(' ');
        if (facts != null && facts.isArray()) {
            for (JsonNode f : facts) {
                sb.append(f.path("name").asText("")).append(' ')
                  .append(f.path("did").asText("")).append(' ')
                  .append(f.path("result").asText("")).append(' ')
                  .append(f.path("player_sees").asText("")).append(' ');
            }
        }
        for (JsonNode ne : deltas.path("newEvents")) {
            sb.append(ne.path("summary").asText("")).append(' ');
        }
        return sb.toString();
    }

    /** 记录玩家到达的地区及其全部上级地区（地区图鉴只展示已探索部分） */
    void recordVisitedRegion(SaveState st, Actor region, List<Actor> allRegions) {
        turnWorldApplier.recordVisitedRegion(st, region, allRegions);
    }
}
