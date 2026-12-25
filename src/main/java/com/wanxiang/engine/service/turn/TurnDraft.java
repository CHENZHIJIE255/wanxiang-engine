package com.wanxiang.engine.service.turn;

import com.fasterxml.jackson.databind.JsonNode;
import com.wanxiang.engine.domain.secret.SecretClaim;
import com.wanxiang.engine.domain.secret.SecretExposure;
import com.wanxiang.engine.domain.agent.AgentContribution;
import com.wanxiang.engine.domain.secret.SecretAccessEntry;
import java.util.List;

/** 事务外准备完成的回合草稿；强类型在 Prepare/Review/Apply 阶段之间传递。 */
public record TurnDraft(String context, List<String> lookups, JsonNode facts,
                        String narration, JsonNode optionsNode, JsonNode deltas,
                        List<AgentContribution> agentContributions,
                        List<SecretExposure> secretExposures,
                        List<SecretClaim> secretClaims,
                        List<SecretAccessEntry> secretAccessEntries) {
}
