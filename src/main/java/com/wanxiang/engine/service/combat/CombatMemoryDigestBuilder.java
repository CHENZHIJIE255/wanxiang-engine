package com.wanxiang.engine.service.combat;

import com.wanxiang.engine.domain.actor.Actor;
import com.wanxiang.engine.domain.combat.CombatIntent;
import com.wanxiang.engine.domain.combat.CombatLogEntry;
import com.wanxiang.engine.domain.combat.CombatLogKind;
import com.wanxiang.engine.domain.combat.CombatOutcome;
import com.wanxiang.engine.domain.combat.CombatState;
import com.wanxiang.engine.domain.combat.CombatVitals;
import com.wanxiang.engine.domain.combat.CombatantState;
import com.wanxiang.engine.domain.shared.Control;
import com.wanxiang.engine.service.prompt.PromptLabels;
import com.wanxiang.engine.service.store.ActorStore;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/** 从战斗终局为每个 AI 参战者构建只读摘要；玩家不生成 AI 主观记忆。 */
@Service
@RequiredArgsConstructor
public class CombatMemoryDigestBuilder {

    private final ActorStore actorStore;

    public List<CombatMemoryDigest> buildAll(CombatState finalState, CombatOutcome outcome) {
        if (finalState == null || outcome == null) return List.of();
        List<CombatMemoryDigest> out = new ArrayList<>();
        for (CombatantState combatant : finalState.combatants()) {
            if (combatant == null || combatant.actorId().isBlank()) continue;
            Actor actor = actorStore.findById(combatant.actorId()).orElse(null);
            if (actor == null || actor.getControl() != Control.AI) continue;
            out.add(build(finalState, outcome, combatant));
        }
        return out;
    }

    public CombatMemoryDigest build(CombatState finalState, CombatOutcome outcome, CombatantState self) {
        boolean draw = outcome.winningSideId() == null;
        boolean won = !draw && self.side().equals(outcome.winningSideId());
        String result = draw ? "draw" : (won ? "win" : "loss");
        List<String> opponents = new ArrayList<>();
        List<String> allies = new ArrayList<>();
        List<String> visibleIds = new ArrayList<>();
        visibleIds.add(self.actorId());
        for (CombatantState other : finalState.combatants()) {
            if (other == null || other.actorId().equals(self.actorId())) continue;
            visibleIds.add(other.actorId());
            if (self.side().equals(other.side())) allies.add(other.name());
            else if (!opponents.contains(other.name())) opponents.add(other.name());
        }
        int dealt = 0;
        int taken = 0;
        for (CombatLogEntry entry : finalState.log()) {
            if (entry == null || entry.kind() != CombatLogKind.DAMAGE) continue;
            if (self.actorId().equals(entry.actorId()) && !self.actorId().equals(entry.targetId())) dealt += entry.amount();
            if (self.actorId().equals(entry.targetId())) taken += entry.amount();
        }
        List<String> relationFacts = relationFacts(finalState, self);
        List<String> highlights = CombatLogNarrator.personalHighlights(finalState, self.actorId(), 8);
        return CombatMemoryDigest.builder()
                .actor(self.actorId(), self.name())
                .result(result)
                .encounter(outcome.encounterId(), outcome.roundNo(), outcome.elapsedMinutes())
                .finalVitals(CombatVitals.of(self))
                .opponents(opponents)
                .allies(allies)
                .damage(dealt, taken)
                .relationFacts(relationFacts)
                .highlights(highlights)
                .visibleActorIds(visibleIds)
                .build();
    }

    private List<String> relationFacts(CombatState finalState, CombatantState self) {
        List<String> facts = new ArrayList<>();
        for (CombatantState other : finalState.combatants()) {
            if (other == null || other.actorId().equals(self.actorId())) continue;
            int targeted = 0;
            int hits = 0;
            int damage = 0;
            int healed = 0;
            for (CombatLogEntry entry : finalState.log()) {
                if (entry == null) continue;
                if (entry.kind() == CombatLogKind.ACTION && other.actorId().equals(entry.actorId())) {
                    CombatIntent intent = entry.intent();
                    if (intent != null && intent.targetIds().contains(self.actorId())) targeted++;
                    else if (intent == null && targetIds(entry).contains(self.actorId())) targeted++;
                }
                if (entry.kind() == CombatLogKind.DAMAGE
                        && other.actorId().equals(entry.actorId())
                        && self.actorId().equals(entry.targetId())) {
                    hits++;
                    damage += entry.amount();
                }
                if (entry.kind() == CombatLogKind.HEAL
                        && other.actorId().equals(entry.actorId())
                        && self.actorId().equals(entry.targetId())) {
                    healed += entry.amount();
                }
            }
            if (targeted == 0 && hits > 0) targeted = hits;
            if (!self.side().equals(other.side()) && targeted > 0) {
                facts.add(PromptLabels.format("combat.030", other.name(), targeted, hits, damage));
            }
            if (healed > 0) {
                facts.add(PromptLabels.format("combat.031", other.name(), healed));
            }
        }
        return facts;
    }

    private static List<String> targetIds(CombatLogEntry entry) {
        if (entry == null || entry.targetId() == null || entry.targetId().isBlank()) return List.of();
        List<String> out = new ArrayList<>();
        for (String part : entry.targetId().split(",")) {
            if (!part.isBlank()) out.add(part.trim());
        }
        return out;
    }
}
