package com.wanxiang.engine.service.combat;

import com.wanxiang.engine.domain.combat.CombatLogEntry;
import com.wanxiang.engine.domain.combat.CombatLogKind;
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
import com.wanxiang.engine.service.MemoryMetadataService;
import com.wanxiang.engine.service.prompt.PromptLabels;
import com.wanxiang.engine.service.state.SaveStateData;
import com.wanxiang.engine.service.store.EventStore;
import com.wanxiang.engine.service.store.MemoryStore;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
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
        List<String> highlights = CombatLogNarrator.highlights(finalState, 6);
        String detailedSummary = highlights.isEmpty() ? summary
                : limit(summary + PromptLabels.get("combat.020")
                + String.join(PromptLabels.get("combat.019"), highlights), 1500);
        Event event = Event.builder()
                .id(idGen.next("e"))
                .day(state.getDay()).hour(state.getHour()).minute(state.getMinute())
                .regionId(state.getLocationId())
                .summary(detailedSummary)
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
            memoryStore.save(personalMemory(state, outcome, finalState, event.getId(), combatant, turnNo));
        }
        recordStoryTurn(state, detailedSummary, turnNo);
        return event;
    }

    private static String limit(String value, int max) {
        if (value == null) return "";
        return value.length() <= max ? value : value.substring(0, max);
    }

    /** 每个参战者的主观战斗记忆：胜负、自身 HP/状态、对手/盟友、造成与承受伤害。 */
    private Memory personalMemory(SaveState state, CombatOutcome outcome, CombatState finalState,
                                  String eventId, CombatantState self, int turnNo) {
        boolean draw = outcome.winningSideId() == null;
        boolean won = !draw && self.side().equals(outcome.winningSideId());
        List<String> opponents = new ArrayList<>();
        List<String> allies = new ArrayList<>();
        List<String> subjects = new ArrayList<>();
        for (CombatantState other : finalState.combatants()) {
            if (other == null || other.actorId().equals(self.actorId())) continue;
            subjects.add(other.actorId());
            if (self.side().equals(other.side())) allies.add(other.name());
            else if (!opponents.contains(other.name())) opponents.add(other.name());
        }
        int dealt = 0;
        int taken = 0;
        for (CombatLogEntry entry : finalState.log()) {
            if (entry == null || entry.kind() != CombatLogKind.DAMAGE) continue;
            if (self.actorId().equals(entry.actorId()) && !self.actorId().equals(entry.targetId())) {
                dealt += entry.amount();
            }
            if (self.actorId().equals(entry.targetId())) taken += entry.amount();
        }
        String statuses = self.statusIds().isEmpty()
                ? PromptLabels.get("combat.003")
                : String.join(PromptLabels.get("combat.004"), self.statusIds());
        String label = draw ? "combat.012" : (won ? "combat.010" : "combat.011");
        String note = PromptLabels.format(label,
                outcome.encounterId(), outcome.roundNo(), self.currentHp(), self.maxHp(), statuses,
                joinNames(opponents), joinNames(allies), dealt, taken);
        List<String> personalLog = CombatLogNarrator.personalHighlights(finalState, self.actorId(), 4);
        if (!personalLog.isEmpty()) {
            note = limit(note + PromptLabels.get("combat.020")
                    + String.join(PromptLabels.get("combat.019"), personalLog), 512);
        }
        String emotion = draw ? PromptLabels.get("combat.009")
                : (won ? PromptLabels.get("combat.007") : PromptLabels.get("combat.008"));
        String keywords = String.join(",", List.of(
                outcome.encounterId(), "combat", self.side(), draw ? "draw" : (won ? "win" : "loss")));
        return Memory.builder()
                .id(idGen.next("m"))
                .actorId(self.actorId())
                .eventId(eventId)
                .note(note)
                .emotion(emotion)
                .salience(0.75)
                .day(state.getDay()).hour(state.getHour()).minute(state.getMinute())
                .important(true)
                .subjectIds(MemoryMetadataService.serializeSubjectIds(subjects))
                .kind("combat")
                .keywords(keywords)
                .turnNo(turnNo)
                .build();
    }

    private static String joinNames(List<String> names) {
        return names.isEmpty() ? PromptLabels.get("combat.003")
                : String.join(PromptLabels.get("combat.004"), names);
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
