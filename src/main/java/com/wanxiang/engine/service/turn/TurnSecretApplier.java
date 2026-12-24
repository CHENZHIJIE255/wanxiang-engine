package com.wanxiang.engine.service.turn;

import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.service.state.SaveStateData;
import com.wanxiang.engine.service.prompt.PromptLabels;
import com.wanxiang.engine.service.secret.SecretClaimService;
import com.wanxiang.engine.service.secret.SecretExposureService;
import com.wanxiang.engine.service.secret.SecretKnowledgeService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;

/** 回合秘密信息落库：暴露台账、未证实指控与 Agent 临场授权知识日志。 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TurnSecretApplier {

    private final SecretExposureService secretExposureService;
    private final SecretClaimService secretClaimService;
    private final SecretKnowledgeService secretKnowledgeService;

    public void migrateLegacyState(SaveState st) {
        secretKnowledgeService.migrateLegacyState(st);
    }

    public void apply(SaveState st, TurnDraft d) {
        // 当前秘密暴露台账落库（过滤器授权来源）并写运行时可读文本 current-secrets.txt
        secretExposureService.applyExposures(st, d.secretExposures());
        // 未证实指控落库（不授予秘密知识，只作为近期 claim 上下文）
        secretClaimService.applyClaims(st, d.secretClaims());
        // Agent 临场授权（grantedSecrets）补写知识日志：已被 exposure/learned_secret 记录的跳过
        List<String> grantedAffected = secretKnowledgeService.recordGrantedSecrets(
                st, d.agentContributions(), SaveStateData.of(st).turnNo() + 1);
        if (!grantedAffected.isEmpty()) {
            for (String id : grantedAffected) secretExposureService.writeCharacterKnowledgeFile(st, id);
            log.info(PromptLabels.get("turn_pipeline.048"), grantedAffected.size());
        }
    }
}
