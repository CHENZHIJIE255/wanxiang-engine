package com.wanxiang.engine.service.turn;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.wanxiang.engine.domain.secret.SecretExposure;
import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.service.character.CharacterAgentService;
import com.wanxiang.engine.service.prompt.PromptLabels;
import com.wanxiang.engine.service.secret.SecretExposureService;
import com.wanxiang.engine.service.character.AgentStageResult;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import java.util.List;

/** 回合角色阶段：运行在场角色 Agent、回收台词/认知并补齐 Agent 泄密暴露台账。 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TurnCharacterStageService {

    public record Result(AgentStageResult agentStage, JsonNode facts,
                         JsonNode factOutForNarrative, List<SecretExposure> secretExposures) {}

    private final CharacterAgentService characterAgentService;
    private final SecretExposureService secretExposureService;
    private final ObjectMapper om;

    public Result run(SaveState st, String input, TurnFactStageService.Result fact) {
        JsonNode factOut = fact.factOut();
        JsonNode baseFacts = factOut.path("facts");
        AgentStageResult agentStage = characterAgentService.runAgents(
                st, input, baseFacts, factOut, fact.prefetchPlan());

        // 角色 Agent 台词/动作公开说出秘密：补入同一暴露台账（听到者 = 本回合在场角色，排除揭示者本人）
        List<SecretExposure> secretExposures = fact.secretExposures();
        List<SecretExposure> agentExposures = secretExposureService.detectAgentExposures(
                st, agentStage.contributions(), agentStage.facts(), factOut);
        if (!agentExposures.isEmpty()) {
            secretExposures = secretExposureService.combineExposures(secretExposures, agentExposures);
            secretExposureService.mergeExposuresInMemory(st, secretExposures);
            log.info(PromptLabels.get("turn_pipeline.026"), agentExposures.size());
        }
        JsonNode facts = agentStage.facts();
        ObjectNode factOutForNarrative = factOut.isObject()
                ? ((ObjectNode) factOut).deepCopy() : om.createObjectNode();
        factOutForNarrative.set("facts", facts);
        return new Result(agentStage, facts, factOutForNarrative, secretExposures);
    }
}
