package com.wanxiang.engine.service.turn;

import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.service.OffscreenAgendaService;
import com.wanxiang.engine.service.PrivateMessageService;
import com.wanxiang.engine.service.state.SaveStateData;
import com.wanxiang.engine.service.character.CharacterAgentService;
import com.wanxiang.engine.service.character.CharacterGoalService;
import com.wanxiang.engine.service.prompt.PromptLabels;
import com.wanxiang.engine.domain.agent.AgentContribution;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import java.util.List;
import java.util.Set;

/** 回合社交落库：角色关系认知、近期目标、私下交流与幕后议程推进。 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TurnSocialApplier {

    private final CharacterAgentService characterAgentService;
    private final CharacterGoalService characterGoalService;
    private final PrivateMessageService privateMessageService;
    private final OffscreenAgendaService offscreenAgendaService;

    public void applyAgentOutputs(SaveState st, TurnDraft d, List<String> eventIds, String relationEvidence) {
        if (d.agentContributions() != null && !d.agentContributions().isEmpty()) {
            int changed = characterAgentService.applyRelations(st, d.agentContributions(), eventIds,
                    relationEvidence, SaveStateData.of(st).turnNo() + 1);
            if (changed > 0) log.info(PromptLabels.get("turn_pipeline.047"), changed);
        }
        // 角色近期目标 / 劝说提案：AI 只能提案，目标角色自己用 goal_updates 修改自己的目标
        characterGoalService.applyAgentOutputs(st, d.agentContributions(), SaveStateData.of(st).turnNo() + 1);
        // 异步私聊：仅收发双方可见，不进入公开 facts/narrative
        privateMessageService.applyAgentOutputs(st, d.agentContributions(), SaveStateData.of(st).turnNo() + 1);
    }

    public int advanceOffscreenAgenda(SaveState st, TurnDraft d, int minutes, Set<String> engagedActorIds) {
        int agendaSteps = offscreenAgendaService.advance(st, minutes, engagedActorIds);
        if (d.agentContributions() != null) {
            for (AgentContribution c : d.agentContributions()) {
                if (c.agendaAdvance()) agendaSteps += offscreenAgendaService.advanceForActor(st, c.actorId());
            }
        }
        if (agendaSteps > 0) log.info(PromptLabels.get("turn_pipeline.049"), agendaSteps);
        return agendaSteps;
    }
}
