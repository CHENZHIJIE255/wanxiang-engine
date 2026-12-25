package com.wanxiang.engine.service.character;

import com.fasterxml.jackson.databind.JsonNode;
import com.wanxiang.engine.domain.agent.AgentContribution;
import com.wanxiang.engine.domain.agent.AgentMemoryNote;
import com.wanxiang.engine.domain.secret.SecretAccessEntry;
import java.util.List;
import java.util.Map;

/** 角色 Agent 阶段结果：合并后的 facts、角色贡献、主观记忆与秘密访问记录。 */
public record AgentStageResult(JsonNode facts, List<AgentContribution> contributions,
                               Map<String, AgentMemoryNote> memoryNotes, List<String> selectedActors,
                               List<SecretAccessEntry> accessEntries) {}
