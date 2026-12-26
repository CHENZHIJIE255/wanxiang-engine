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
        CombatState next = state.damage(targetId, command.amount());
        int applied = before.currentHp() - next.combatant(targetId).orElseThrow().currentHp();
        CombatLogEntry entry = new CombatLogEntry(state.roundNo(), CombatLogKind.DAMAGE, actorId, targetId, applied, "");
        return next.appendLog(entry);
    }

    private static CombatState heal(CombatState state, HealCommand command) {
        if (command.amount() <= 0) throw new IllegalArgumentException("Heal amount must be positive");
        String targetId = requireTarget(state, command.targetId());
        String actorId = sourceActor(state, command.actorId());
        CombatantState before = state.combatant(targetId).orElseThrow();
        CombatState next = state.heal(targetId, command.amount());
        int applied = next.combatant(targetId).orElseThrow().currentHp() - before.currentHp();
        CombatLogEntry entry = new CombatLogEntry(state.roundNo(), CombatLogKind.HEAL, actorId, targetId, applied, "");
        return next.appendLog(entry);
    }

    private static CombatState addStatus(CombatState state, AddStatusCommand command) {
        String targetId = requireTarget(state, command.targetId());
        String actorId = sourceActor(state, command.actorId());
        String statusId = requireStatus(command.statusId());
        CombatantState before = state.combatant(targetId).orElseThrow();
        if (before.statusIds().contains(statusId)) return state;
        CombatState next = state.addStatus(targetId, statusId);
        CombatLogEntry entry = new CombatLogEntry(state.roundNo(), CombatLogKind.STATUS_ADD, actorId, targetId, 0, statusId);
        return next.appendLog(entry);
    }

    private static CombatState removeStatus(CombatState state, RemoveStatusCommand command) {
        String targetId = requireTarget(state, command.targetId());
        String actorId = sourceActor(state, command.actorId());
        String statusId = requireStatus(command.statusId());
        CombatantState before = state.combatant(targetId).orElseThrow();
        if (!before.statusIds().contains(statusId)) return state;
        CombatState next = state.removeStatus(targetId, statusId);
        CombatLogEntry entry = new CombatLogEntry(state.roundNo(), CombatLogKind.STATUS_REMOVE, actorId, targetId, 0, statusId);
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
                "side=" + joiner.side());
        return next.appendLog(entry);
    }

    private static CombatState advanceTurn(CombatState state) {
        if (state.turnOrder().isEmpty()) return state;
        CombatState next = state.advanceTurn();
        CombatLogEntry entry = new CombatLogEntry(next.roundNo(), CombatLogKind.TURN_ADVANCE, "", "",
                0, "activeTurnIndex=" + next.activeTurnIndex());
        return next.appendLog(entry);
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
