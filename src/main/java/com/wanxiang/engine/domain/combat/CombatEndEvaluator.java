package com.wanxiang.engine.domain.combat;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** 战斗结束判定：按活跃 side 数量判定，HP 0 或终局状态视为该战斗者不可行动（不自动等于死亡）。 */
public final class CombatEndEvaluator {

    public static final Set<String> TERMINAL_STATUSES = Set.of(
            "dead", "unconscious", "incapacitated", "defeated", "fled", "captured", "surrendered");

    private CombatEndEvaluator() {
    }

    public static boolean isActive(CombatantState combatant) {
        if (combatant == null) return false;
        if (combatant.currentHp() <= 0) return false;
        for (String status : combatant.statusIds()) {
            if (status != null && TERMINAL_STATUSES.contains(status)) return false;
        }
        return true;
    }

    public static boolean isEnded(CombatState state) {
        if (state == null) return true;
        return activeSides(state).size() <= 1;
    }

    public static Set<String> activeSides(CombatState state) {
        Set<String> sides = new LinkedHashSet<>();
        if (state == null) return sides;
        for (CombatantState c : state.combatants()) {
            if (isActive(c)) sides.add(c.side());
        }
        return sides;
    }

    public static Optional<CombatOutcome> outcomeIfEnded(CombatState state) {
        if (state == null || !isEnded(state)) return Optional.empty();
        Set<String> activeSides = activeSides(state);
        List<String> surviving = new ArrayList<>(activeSides);
        String winner = activeSides.size() == 1 ? activeSides.iterator().next() : null;

        Set<String> allSides = new LinkedHashSet<>();
        List<String> activeActors = new ArrayList<>();
        List<String> defeatedActors = new ArrayList<>();
        for (CombatantState c : state.combatants()) {
            if (c == null) continue;
            allSides.add(c.side());
            if (isActive(c)) activeActors.add(c.actorId());
            else defeatedActors.add(c.actorId());
        }
        List<String> eliminated = new ArrayList<>();
        for (String side : allSides) if (!activeSides.contains(side)) eliminated.add(side);
        return Optional.of(new CombatOutcome(
                state.encounterId(), winner, surviving, eliminated,
                activeActors, defeatedActors, state.roundNo(), state.elapsedMinutes(), state.revision()));
    }
}
