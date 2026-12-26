package com.wanxiang.engine.service.combat;

import com.wanxiang.engine.domain.combat.CombatOutcome;
import com.wanxiang.engine.domain.combat.CombatState;
import com.wanxiang.engine.domain.combat.CombatantState;
import com.wanxiang.engine.domain.event.Event;
import com.wanxiang.engine.domain.event.EventActor;
import com.wanxiang.engine.domain.event.Memory;
import com.wanxiang.engine.domain.shared.EventRole;
import com.wanxiang.engine.domain.shared.Scope;
import com.wanxiang.engine.domain.state.RecentTurn;
import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.domain.state.TurnOption;
import com.wanxiang.engine.service.IdGen;
import com.wanxiang.engine.service.prompt.PromptLabels;
import com.wanxiang.engine.service.state.SaveStateData;
import com.wanxiang.engine.service.store.EventStore;
import com.wanxiang.engine.service.store.MemoryStore;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** 战斗结果写入共享事件/记忆：只在战斗结束提交事务内调用。 */
@Service
@RequiredArgsConstructor
public class CombatOutcomeApplier {

    private final EventStore eventStore;
    private final MemoryStore memoryStore;
    private final IdGen idGen;

    public Event apply(SaveState state, CombatOutcome outcome, CombatState finalState, int turnNo) {
        if (state == null || outcome == null || finalState == null) {
            throw new IllegalArgumentException("Combat outcome apply requires state, outcome and final combat state");
        }
        String summary = summary(outcome);
        Event event = Event.builder()
                .id(idGen.next("e"))
                .day(state.getDay()).hour(state.getHour()).minute(state.getMinute())
                .regionId(state.getLocationId())
                .summary(summary)
                .importance(0.8)
                .scope(Scope.LOCAL)
                .turnNo(turnNo)
                .build();
        eventStore.save(event);
        Set<String> actors = new LinkedHashSet<>();
        for (CombatantState combatant : finalState.combatants()) {
            if (combatant == null || combatant.actorId().isBlank()) continue;
            if (!actors.add(combatant.actorId())) continue;
            eventStore.saveEventActor(EventActor.builder()
                    .eventId(event.getId()).actorId(combatant.actorId()).role(EventRole.ACTOR).build());
            memoryStore.save(Memory.builder()
                    .id(idGen.next("m"))
                    .actorId(combatant.actorId())
                    .eventId(event.getId())
                    .note(summary)
                    .emotion(PromptLabels.get("combat.005"))
                    .salience(0.7)
                    .day(state.getDay()).hour(state.getHour()).minute(state.getMinute())
                    .important(true)
                    .kind("combat")
                    .keywords(event.getId())
                    .turnNo(turnNo)
                    .build());
        }
        recordStoryTurn(state, summary, turnNo);
        return event;
    }

    /** 把战斗结果写入页面可恢复的上一回合叙事/历史，避免结算后刷新回退到战前旧场面。 */
    private void recordStoryTurn(SaveState state, String summary, int turnNo) {
        SaveStateData data = SaveStateData.of(state);
        data.lastNarration(summary);
        data.lastTurnOptions(List.of());
        data.appendRecentTurn(new RecentTurn(
                turnNo,
                state.getDay(),
                state.getHour(),
                state.getMinute(),
                PromptLabels.get("combat.006"),
                summary,
                List.<TurnOption>of(),
                data.ending()), 20);
    }

    private String summary(CombatOutcome outcome) {
        String winner = outcome.winningSideId() == null
                ? PromptLabels.get("combat.002") : outcome.winningSideId();
        String surviving = outcome.survivingSideIds().isEmpty()
                ? PromptLabels.get("combat.003") : String.join(PromptLabels.get("combat.004"), outcome.survivingSideIds());
        String eliminated = outcome.eliminatedSideIds().isEmpty()
                ? PromptLabels.get("combat.003") : String.join(PromptLabels.get("combat.004"), outcome.eliminatedSideIds());
        return PromptLabels.format("combat.001",
                outcome.encounterId(), winner, surviving, eliminated, outcome.roundNo());
    }
}
