package com.wanxiang.engine.service.turn;

import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.service.ActorLocationService;
import com.wanxiang.engine.service.SideQuestService;
import com.wanxiang.engine.service.StallGuardService;
import com.wanxiang.engine.service.character.CharacterGoalService;
import com.wanxiang.engine.service.context.ContextBuilder;
import com.wanxiang.engine.service.read.ActorReader;
import com.wanxiang.engine.service.scenario.ScenarioPromptService;
import com.wanxiang.engine.service.secret.SecretClaimService;
import com.wanxiang.engine.service.state.SaveStateData;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** 事实阶段提示词上下文组装：系统提示词、玩法上下文块、anti-stall 指令与回合通知清理。 */
@Service
@RequiredArgsConstructor
public class TurnFactPromptContext {

    public record Context(String factsSystem, String context, String antiStall) {}

    private final ScenarioPromptService scenarioPromptService;
    private final ContextBuilder contextBuilder;
    private final ActorLocationService actorLocationService;
    private final SideQuestService sideQuestService;
    private final CharacterGoalService characterGoalService;
    private final SecretClaimService secretClaimService;
    private final StallGuardService stallGuardService;
    private final ActorReader actorReader;

    public Context build(SaveState st, String input) throws Exception {
        String factsSystem = scenarioPromptService.append("facts",
                scenarioPromptService.loadPrompt("facts.txt"),
                TurnSupport.protagonistName(st, actorReader));
        String context = contextBuilder.build(st, input);
        String actorLocations = actorLocationService.contextBlock(st);
        if (!actorLocations.isBlank()) context = context + "\n" + actorLocations + "\n";
        String sideQuestCtx = sideQuestService.contextBlock(st);
        if (!sideQuestCtx.isBlank()) context = context + "\n" + sideQuestCtx + "\n";
        String goalCtx = characterGoalService.contextBlock(st);
        if (!goalCtx.isBlank()) context = context + "\n" + goalCtx + "\n";
        String claimCtx = secretClaimService.contextBlock(st);
        if (!claimCtx.isBlank()) context = context + "\n" + claimCtx + "\n";
        String antiStall = stallGuardService.directive(st);
        if (!antiStall.isBlank()) context = context + "\n" + antiStall + "\n";
        SaveStateData data = SaveStateData.of(st);
        data.clearTurnNotices();
        data.clearGoalNotices();
        return new Context(factsSystem, context, antiStall);
    }
}
