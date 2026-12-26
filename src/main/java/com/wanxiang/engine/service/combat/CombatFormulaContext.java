package com.wanxiang.engine.service.combat;

import com.wanxiang.engine.domain.combat.CombatFormulaView;
import com.wanxiang.engine.domain.combat.CombatantView;
import com.wanxiang.engine.domain.rules.FormulaContext;
import com.wanxiang.engine.domain.rules.FormulaValue;

import java.util.List;

/** 从 CombatFormulaView 只读快照取数的公式上下文；不访问数据库或可变引擎状态。 */
public final class CombatFormulaContext implements FormulaContext {

    private final CombatFormulaView view;

    public CombatFormulaContext(CombatFormulaView view) {
        if (view == null) throw new IllegalArgumentException("Combat formula view is required");
        this.view = view;
    }

    @Override
    public FormulaValue variable(String name) {
        return resolve(List.of(name));
    }

    @Override
    public FormulaValue resolve(List<String> path) {
        if (path == null || path.isEmpty()) throw new IllegalArgumentException("Variable path is required");
        if (path.size() == 1) return selfValue(path.get(0));
        if (path.size() == 2 && "self".equals(path.get(0))) return selfValue(path.get(1));
        if (path.size() == 2 && "target".equals(path.get(0))) {
            if (view.target() == null) throw new IllegalArgumentException("No target bound for formula");
            return actorValue(view.target(), path.get(1));
        }
        throw new IllegalArgumentException("Unknown combat variable: " + String.join(".", path));
    }

    private FormulaValue selfValue(String field) {
        return actorValue(view.self(), field);
    }

    private FormulaValue actorValue(CombatantView actor, String field) {
        return switch (field) {
            case "hp" -> FormulaValue.of(actor.currentHp());
            case "maxHp" -> FormulaValue.of(actor.maxHp());
            case "name" -> FormulaValue.of(actor.name());
            case "side" -> FormulaValue.of(actor.side());
            case "actorId" -> FormulaValue.of(actor.actorId());
            case "round" -> FormulaValue.of(view.roundNo());
            case "encounterId" -> FormulaValue.of(view.encounterId());
            default -> FormulaValue.of(actor.stats().require(field));
        };
    }

    @Override
    public boolean hasStatus(String statusId) {
        return statusId != null && view.self().statusIds().contains(statusId.trim());
    }

    @Override
    public boolean hasItem(String itemId) {
        return itemId != null && view.self().itemIds().contains(itemId.trim());
    }

    @Override
    public int distance(String fromId, String toId) {
        // 位置/距离规则尚未接入战斗状态；明确返回 0，后续由遭遇场景适配器替换。
        return 0;
    }
}
