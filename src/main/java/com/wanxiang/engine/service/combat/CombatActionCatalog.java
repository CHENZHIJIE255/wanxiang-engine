package com.wanxiang.engine.service.combat;

import com.wanxiang.engine.domain.combat.ActionDef;
import com.wanxiang.engine.domain.combat.ActionTargetMode;
import com.wanxiang.engine.domain.combat.CheckSpec;
import com.wanxiang.engine.domain.combat.Effect;
import com.wanxiang.engine.domain.combat.EffectTarget;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** 行动定义目录；MVP 提供简单默认动作，剧本后续可追加自定义动作/技能。 */
@Component
public class CombatActionCatalog {

    public static final String BASIC_ATTACK = "basic_attack";
    public static final String DEFEND = "defend";

    private final Map<String, ActionDef> actions = new LinkedHashMap<>();
    private final List<ActionDef> defaults;

    public CombatActionCatalog() {
        defaults = List.of(
                new ActionDef(
                        BASIC_ATTACK,
                        "基础攻击",
                        ActionTargetMode.SINGLE_OPPONENT,
                        List.of(),
                        new CheckSpec("attack", "1d20", 12, 0, "basic attack"),
                        List.of(new Effect.Damage(EffectTarget.TARGET, "1d6"))),
                new ActionDef(
                        DEFEND,
                        "防御",
                        ActionTargetMode.SELF,
                        List.of(),
                        null,
                        List.of(new Effect.AddStatus(EffectTarget.SELF, "defending"))));
        actions.putAll(index(defaults));
    }

    private static Map<String, ActionDef> index(List<ActionDef> defs) {
        Map<String, ActionDef> out = new LinkedHashMap<>();
        for (ActionDef def : defs) {
            if (def != null) out.put(def.id(), def);
        }
        return out;
    }

    public synchronized void register(ActionDef def) {
        if (def == null) throw new IllegalArgumentException("Action definition is required");
        actions.put(def.id(), def);
    }

    /** 剧本装载/切换时重建目录：内置默认动作 + 当前剧本编译后的动作（同 id 覆盖默认）。 */
    public synchronized void loadScenarioActions(List<ActionDef> defs) {
        actions.clear();
        actions.putAll(index(defaults));
        if (defs != null) {
            for (ActionDef def : defs) if (def != null) actions.put(def.id(), def);
        }
    }

    public synchronized Optional<ActionDef> find(String id) {
        if (id == null || id.isBlank()) return Optional.empty();
        return Optional.ofNullable(actions.get(id.trim()));
    }

    public synchronized List<ActionDef> all() {
        return new ArrayList<>(actions.values());
    }
}
