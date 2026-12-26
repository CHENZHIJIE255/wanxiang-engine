package com.wanxiang.engine.domain.combat;

import java.util.ArrayList;
import java.util.List;

/** 战斗内部纯状态机：命令校验 + 不可变状态转换 + 战斗日志；不负责持久化。 */
public final class CombatStateMachine {

    private CombatStateMachine() {
    }

    public static CombatState apply(CombatState state, CombatCommand command) {
        if (state == null) throw new IllegalArgumentException("Combat state is required");
        if (command == null) throw new IllegalArgumentException("Combat command is required");
        if (command instanceof DamageCommand c) return damage(state, c);
        if (command instanceof HealCommand c) return heal(state, c);
        if (command instanceof AddStatusCommand c) return addStatus(state, c);
        if (command instanceof RemoveStatusCommand c) return removeStatus(state, c);
        if (command instanceof JoinCombatCommand c) return join(state, c);
        if (command instanceof AdvanceTurnCommand c) return advanceTurn(state);
        throw new IllegalArgumentException("Unsupported combat command: " + command);
    }

    private static CombatState damage(CombatState state, DamageCommand command) {
        if (command.amount() <= 0) throw new IllegalArgumentException("Damage amount must be positive");
        String targetId = requireTarget(state, command.targetId());
        String actorId = sourceActor(state, command.actorId());
        CombatantState before = state.combatant(targetId).orElseThrow();
        CombatVitals actorVitals = CombatVitals.of(state.combatant(actorId).orElse(null));
        CombatVitals targetVitals = CombatVitals.of(before);
        CombatState next = state.damage(targetId, command.amount());
        int applied = before.currentHp() - next.combatant(targetId).orElseThrow().currentHp();
        CombatLogEntry entry = new CombatLogEntry(state.roundNo(), CombatLogKind.DAMAGE, actorId, targetId,
                applied, "", actorVitals, targetVitals);
        return next.appendLog(entry);
    }

    private static CombatState heal(CombatState state, HealCommand command) {
        if (command.amount() <= 0) throw new IllegalArgumentException("Heal amount must be positive");
        String targetId = requireTarget(state, command.targetId());
        String actorId = sourceActor(state, command.actorId());
        CombatantState before = state.combatant(targetId).orElseThrow();
        CombatVitals actorVitals = CombatVitals.of(state.combatant(actorId).orElse(null));
        CombatVitals targetVitals = CombatVitals.of(before);
        CombatState next = state.heal(targetId, command.amount());
        int applied = next.combatant(targetId).orElseThrow().currentHp() - before.currentHp();
        CombatLogEntry entry = new CombatLogEntry(state.roundNo(), CombatLogKind.HEAL, actorId, targetId,
                applied, "", actorVitals, targetVitals);
        return next.appendLog(entry);
    }

    private static CombatState addStatus(CombatState state, AddStatusCommand command) {
        String targetId = requireTarget(state, command.targetId());
        String actorId = sourceActor(state, command.actorId());
        String statusId = requireStatus(command.statusId());
        CombatantState before = state.combatant(targetId).orElseThrow();
        if (before.statusIds().contains(statusId)) return state;
        CombatVitals actorVitals = CombatVitals.of(state.combatant(actorId).orElse(null));
        CombatVitals targetVitals = CombatVitals.of(before);
        CombatState next = state.addStatus(targetId, statusId);
        CombatLogEntry entry = new CombatLogEntry(state.roundNo(), CombatLogKind.STATUS_ADD, actorId, targetId,
                0, statusId, actorVitals, targetVitals);
        return next.appendLog(entry);
    }

    private static CombatState removeStatus(CombatState state, RemoveStatusCommand command) {
        String targetId = requireTarget(state, command.targetId());
        String actorId = sourceActor(state, command.actorId());
        String statusId = requireStatus(command.statusId());
        CombatantState before = state.combatant(targetId).orElseThrow();
        if (!before.statusIds().contains(statusId)) return state;
        CombatVitals actorVitals = CombatVitals.of(state.combatant(actorId).orElse(null));
        CombatVitals targetVitals = CombatVitals.of(before);
        CombatState next = state.removeStatus(targetId, statusId);
        CombatLogEntry entry = new CombatLogEntry(state.roundNo(), CombatLogKind.STATUS_REMOVE, actorId, targetId,
                0, statusId, actorVitals, targetVitals);
        return next.appendLog(entry);
    }

    private static CombatState join(CombatState state, JoinCombatCommand command) {
        CombatantState joiner = command.combatant();
        if (joiner == null) throw new IllegalArgumentException("Combatant state is required");
        if (joiner.side().isBlank()) throw new IllegalArgumentException("Combatant side is required");
        if (state.combatant(joiner.actorId()).isPresent() || state.turnOrder().contains(joiner.actorId())) {
            throw new IllegalArgumentException("Combatant already in encounter: " + joiner.actorId());
        }
        List<String> order = new ArrayList<>(state.turnOrder());
        order.add(joiner.actorId());
        List<CombatantState> combatants = new ArrayList<>(state.combatants());
        combatants.add(joiner);
        CombatState next = new CombatState(
                state.encounterId(), state.roundNo(), order, state.activeTurnIndex(),
                combatants, state.elapsedMinutes(), state.revision(), state.log());
        CombatLogEntry entry = new CombatLogEntry(state.roundNo(), CombatLogKind.JOIN, joiner.actorId(), "", 0,
                "side=" + joiner.side(), CombatVitals.of(joiner), null);
        return next.appendLog(entry);
    }

    private static CombatState advanceTurn(CombatState state) {
        if (state.turnOrder().isEmpty()) return state;
        boolean anyActive = state.combatants().stream().anyMatch(CombatEndEvaluator::isActive);
        if (!anyActive) return state;
        int size = state.turnOrder().size();
        int nextIndex = state.activeTurnIndex();
        int rounds = 0;
        for (int i = 0; i < size; i++) {
            nextIndex++;
            if (nextIndex >= size) {
                nextIndex = 0;
                rounds++;
            }
            String actorId = state.turnOrder().get(nextIndex);
            boolean active = state.combatant(actorId).map(CombatEndEvaluator::isActive).orElse(false);
            if (!active) continue;
            int nextRound = state.roundNo() + rounds;
            // 抽象回合时间：每完成一圈（+1 round）消耗 1 分钟，战斗结束统一结算到世界时钟。
            int nextElapsed = state.elapsedMinutes() + rounds;
            CombatState next = new CombatState(
                    state.encounterId(), nextRound, state.turnOrder(), nextIndex,
                    state.combatants(), nextElapsed, state.revision(), state.log());
            CombatLogEntry entry = new CombatLogEntry(nextRound, CombatLogKind.TURN_ADVANCE, "", "",
                    0, "activeTurnIndex=" + nextIndex);
            return next.appendLog(entry);
        }
        return state;
    }

    private static String requireTarget(CombatState state, String targetId) {
        String id = targetId == null ? "" : targetId.trim();
        if (id.isBlank() || state.combatant(id).isEmpty()) {
            throw new IllegalArgumentException("Unknown combatant: " + targetId);
        }
        return id;
    }

    private static String sourceActor(CombatState state, String actorId) {
        String id = actorId == null ? "" : actorId.trim();
        if (!id.isBlank() && state.combatant(id).isEmpty()) {
            throw new IllegalArgumentException("Unknown source actor: " + actorId);
        }
        return id;
    }

    private static String requireStatus(String statusId) {
        String id = statusId == null ? "" : statusId.trim();
        if (id.isBlank()) throw new IllegalArgumentException("statusId is required");
        return id;
    }
}
