package com.wanxiang.engine.service.turn;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.wanxiang.engine.domain.event.EventActor;
import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.service.knowledge.KnowledgeService;
import com.wanxiang.engine.service.read.ActorReader;
import com.wanxiang.engine.service.read.ActorView;
import com.wanxiang.engine.service.store.EventStore;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 回合响应组装：只向玩家暴露可见事实、玩家目击事件与渲染结果。 */
@Service
@RequiredArgsConstructor
public class TurnResponseAssembler {

    private final EventStore eventStore;
    private final ActorReader actorReader;
    private final ObjectMapper om;

    public Map<String, Object> assemble(SaveState snapshot, TurnDraft draft, TurnApplied applied) {
        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("narration", draft.narration());
        resp.put("options", om.convertValue(draft.optionsNode(), List.class));
        resp.put("clock", Map.of("day", applied.day(), "hour", applied.hour(), "minute", applied.minute()));
        resp.put("turnNo", applied.turnNo());
        resp.put("nodeOrd", applied.nodeOrd());
        resp.put("ending", applied.ending());
        resp.put("finished", applied.ending() != null);
        // 公开响应只返回玩家作为目击者的事件 id（玩家也只是普通观察者）
        Set<String> playerEventIds = new HashSet<>();
        if (snapshot.getPlayerId() != null) {
            for (EventActor ea : eventStore.findEventActorsByActorId(snapshot.getPlayerId())) playerEventIds.add(ea.getEventId());
        }
        resp.put("events", applied.eventIds().stream().filter(playerEventIds::contains).toList());
        resp.put("scheduledEvents", applied.scheduledEvents());
        // 玩家可见的只给 full 事实；partial/hidden 的原始事实与 GM 上下文不放进公开响应
        ArrayNode publicFacts = om.createArrayNode();
        ActorView publicPlayer = actorReader.find(snapshot.getPlayerId()).orElse(null);
        if (draft.facts() != null && draft.facts().isArray()) {
            for (JsonNode f : draft.facts()) {
                if (!"full".equals(f.path("visible").asText("full"))) continue;
                if (publicPlayer != null && !KnowledgeService.perceivesFactView(publicPlayer, f)) continue;
                ObjectNode pub = f.deepCopy();
                // perceived_by 是 GM/引擎内部元数据（可能含未识破角色 id），不放进公开响应
                pub.remove("perceived_by");
                publicFacts.add(pub);
            }
        }
        resp.put("facts", om.convertValue(publicFacts, List.class));
        resp.put("lookups", draft.lookups());
        return resp;
    }
}
