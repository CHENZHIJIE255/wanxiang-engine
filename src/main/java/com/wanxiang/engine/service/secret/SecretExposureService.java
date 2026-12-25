package com.wanxiang.engine.service.secret;

import com.fasterxml.jackson.databind.JsonNode;
import com.wanxiang.engine.domain.agent.AgentContribution;
import com.wanxiang.engine.domain.secret.SecretExposure;
import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.service.prompt.PromptLabels;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

/**
 * 秘密暴露门面（Facade）：对外保持原入口，内部委托给
 * - SecretExposureDetector：构造/合并 exposure；
 * - SecretStateStore：持久化 exposure / 知识日志 / 缓存；
 * - SecretKnowledgeService：把 heardBy 写入角色知识账本与关系；
 * - SecretRuntimeFileWriter：写运行时文件。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SecretExposureService {

    private final SecretExposureDetector detector;
    private final SecretStateStore stateStore;
    private final SecretKnowledgeService secretKnowledgeService;
    private final SecretRuntimeFileWriter fileWriter;

    public List<SecretExposure> detectPlayerExposures(SaveState st, String playerInput, JsonNode facts, JsonNode factRoot) {
        return detector.detectFromFactsAndInput(st, playerInput, facts, factRoot);
    }

    public List<SecretExposure> detectAgentExposures(SaveState st, List<AgentContribution> contributions,
                                                     JsonNode facts, JsonNode factRoot) {
        return detector.detectFromAgentOutputs(st, contributions, facts, factRoot);
    }

    public List<SecretExposure> combineExposures(List<SecretExposure> base, List<SecretExposure> more) {
        return detector.combineExposures(base, more);
    }

    public LinkedHashSet<String> presentActorIds(SaveState st, JsonNode facts, JsonNode factRoot) {
        return detector.presentActorIds(st, facts, factRoot);
    }

    /** 快照合并：事务外准备阶段让本回合角色视图/校验器立刻获得 heardBy 授权，不落库 */
    public void mergeExposuresInMemory(SaveState st, List<SecretExposure> exposures) {
        if (st == null || exposures == null || exposures.isEmpty()) return;
        stateStore.putMergedExposures(st, exposures);
    }

    /** 事务内落库台账 + 写入听到者的角色级知识日志/关系/印象 + 写运行时文件（空暴露也刷新为本回合空快照） */
    public void applyExposures(SaveState st, List<SecretExposure> exposures) {
        if (st == null) return;
        List<SecretExposure> safe = exposures == null ? List.of() : exposures;
        if (!safe.isEmpty()) {
            stateStore.putMergedExposures(st, safe);
            int recorded = secretKnowledgeService.recordExposureKnowledge(st, safe);
            if (recorded > 0) log.info(PromptLabels.get("secret_exposure.001"), recorded);
        }
        fileWriter.writeExposures(st, safe);
        if (!safe.isEmpty()) {
            List<String> affected = new ArrayList<>();
            for (SecretExposure e : safe) {
                for (String id : e.heardBy()) if (!affected.contains(id)) affected.add(id);
                if (affected.size() > 60) break;
            }
            fileWriter.writeCharacterKnowledgeFiles(st, affected);
        }
    }

    public void writeCharacterKnowledgeFile(SaveState st, String actorId) {
        fileWriter.writeCharacterKnowledgeFile(st, actorId);
    }

    public void resetRuntimeFiles() {
        fileWriter.resetRuntimeFiles();
    }
}
