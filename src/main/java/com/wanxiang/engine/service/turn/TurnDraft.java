package com.wanxiang.engine.service.turn;

import com.fasterxml.jackson.databind.JsonNode;
import com.wanxiang.engine.service.character.CharacterAgentService;

import java.util.List;
import java.util.Map;

/** 事务外准备完成的回合草稿；强类型在 Prepare/Review/Apply 阶段之间传递。 */
public record TurnDraft(String context, List<String> lookups, JsonNode facts,
                        String narration, JsonNode optionsNode, JsonNode deltas,
                        List<CharacterAgentService.AgentContribution> agentContributions,
                        List<Map<String, Object>> secretExposures,
                        List<Map<String, Object>> secretClaims) {}
