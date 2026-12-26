package com.wanxiang.engine.service.combat;

import com.wanxiang.engine.domain.combat.CombatCheckOutcome;
import com.wanxiang.engine.domain.combat.CombatIntent;
import com.wanxiang.engine.domain.combat.CombatLogEntry;
import com.wanxiang.engine.domain.combat.CombatState;
import com.wanxiang.engine.domain.combat.CombatVitals;
import com.wanxiang.engine.domain.combat.CombatantState;
import com.wanxiang.engine.service.prompt.PromptLabels;

import java.util.ArrayList;
import java.util.List;

/** 战斗日志 → 可读事件/记忆摘要：只格式化结构化日志，不产生新状态或随机结果。 */
public final class CombatLogNarrator {

    private CombatLogNarrator() {
    }

    /** 全局战斗经过摘要（用于战斗事件，最多 limit 条）。 */
    public static List<String> highlights(CombatState state, int limit) {
        return collect(state, null, limit);
    }

    /** 单个参战者视角摘要：涉及自己行动或自己被作用的关键经过（self 显示为“你”）。 */
    public static List<String> personalHighlights(CombatState state, String viewerActorId, int limit) {
        if (viewerActorId == null || viewerActorId.isBlank()) return List.of();
        return collect(state, viewerActorId.trim(), limit);
    }

    private static List<String> collect(CombatState state, String viewerActorId, int limit) {
        if (state == null || limit <= 0) return List.of();
        List<String> out = new ArrayList<>();
        for (CombatLogEntry entry : state.log()) {
            if (entry == null) continue;
            if (viewerActorId != null && !relevantTo(entry, viewerActorId)) continue;
            String line = describe(state, entry, viewerActorId);
            if (line.isBlank()) continue;
            out.add(line);
            if (out.size() >= limit) break;
        }
        return out;
    }

    private static boolean relevantTo(CombatLogEntry entry, String viewerActorId) {
        if (viewerActorId.equals(entry.actorId()) || viewerActorId.equals(entry.targetId())) return true;
        CombatIntent intent = entry.intent();
        return intent != null && intent.targetIds().contains(viewerActorId);
    }

    private static String describe(CombatState state, CombatLogEntry entry, String viewerActorId) {
        String actor = who(state, entry.actorId(), viewerActorId);
        if (entry.kind() == com.wanxiang.engine.domain.combat.CombatLogKind.ACTION) {
            return describeIntent(state, actor, entry.intent(), viewerActorId);
        }
        if (entry.kind() == com.wanxiang.engine.domain.combat.CombatLogKind.CHECK) {
            return describeCheck(actor, entry.intent(), entry.check());
        }
        String target = who(state, entry.targetId(), viewerActorId);
        CombatVitals av = entry.actorVitals();
        CombatVitals tv = entry.targetVitals();
        return switch (entry.kind()) {
            case DAMAGE -> av != null && tv != null
                    ? PromptLabels.format("combat.021", actor, av.currentHp(), av.maxHp(),
                            target, tv.currentHp(), tv.maxHp(), entry.amount())
                    : PromptLabels.format("combat.014", actor, target, entry.amount());
            case HEAL -> av != null && tv != null
                    ? PromptLabels.format("combat.022", actor, av.currentHp(), av.maxHp(),
                            target, tv.currentHp(), tv.maxHp(), entry.amount())
                    : PromptLabels.format("combat.015", actor, target, entry.amount());
            case STATUS_ADD -> av != null && tv != null
                    ? PromptLabels.format("combat.023", actor, av.currentHp(), av.maxHp(),
                            target, tv.currentHp(), tv.maxHp(), entry.detail())
                    : PromptLabels.format("combat.016", actor, target, entry.detail());
            case STATUS_REMOVE -> av != null && tv != null
                    ? PromptLabels.format("combat.024", actor, av.currentHp(), av.maxHp(),
                            target, tv.currentHp(), tv.maxHp(), entry.detail())
                    : PromptLabels.format("combat.017", actor, target, entry.detail());
            case JOIN -> {
                String side = entry.detail().startsWith("side=")
                        ? entry.detail().substring("side=".length()) : entry.detail();
                yield av != null
                        ? PromptLabels.format("combat.025", actor, av.currentHp(), av.maxHp(), side)
                        : PromptLabels.format("combat.018", actor, side);
            }
            default -> "";
        };
    }

    private static String describeIntent(CombatState state, String actor, CombatIntent intent,
                                         String viewerActorId) {
        if (intent == null) return "";
        List<String> names = new ArrayList<>();
        for (String targetId : intent.targetIds()) names.add(who(state, targetId, viewerActorId));
        String targets = names.isEmpty() ? PromptLabels.get("combat.003")
                : String.join(PromptLabels.get("combat.004"), names);
        return intent.reason().isBlank()
                ? PromptLabels.format("combat.026", actor, intent.actionName(), targets)
                : PromptLabels.format("combat.027", actor, intent.actionName(), targets, intent.reason());
    }

    private static String describeCheck(String actor, CombatIntent intent, CombatCheckOutcome check) {
        if (check == null) return "";
        String action = intent == null || intent.actionName().isBlank() ? check.attribute() : intent.actionName();
        return PromptLabels.format(check.success() ? "combat.028" : "combat.029",
                actor, action, check.total(), check.dc());
    }

    private static String who(CombatState state, String actorId, String viewerActorId) {
        if (actorId == null || actorId.isBlank()) return PromptLabels.get("combat.003");
        if (viewerActorId != null && viewerActorId.equals(actorId)) return PromptLabels.get("combat.013");
        for (CombatantState c : state.combatants()) {
            if (c != null && actorId.equals(c.actorId())) {
                return c.name() == null || c.name().isBlank() ? actorId : c.name();
            }
        }
        return actorId;
    }
}
