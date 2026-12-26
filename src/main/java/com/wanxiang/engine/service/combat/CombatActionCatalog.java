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

    public CombatActionCatalog() {
        registerDefaults();
    }

    public synchronized void register(ActionDef def) {
        if (def == null) throw new IllegalArgumentException("Action definition is required");
        actions.put(def.id(), def);
    }

    public synchronized Optional<ActionDef> find(String id) {
        if (id == null || id.isBlank()) return Optional.empty();
        return Optional.ofNullable(actions.get(id.trim()));
    }

    public synchronized List<ActionDef> all() {
        return new ArrayList<>(actions.values());
    }

    private void registerDefaults() {
        register(new ActionDef(
                BASIC_ATTACK,
                "基础攻击",
                ActionTargetMode.SINGLE_OPPONENT,
                List.of(),
                new CheckSpec("attack", "1d20", 12, 0, "basic attack"),
                List.of(new Effect.Damage(EffectTarget.TARGET, "1d6"))));
        register(new ActionDef(
                DEFEND,
                "防御",
                ActionTargetMode.SELF,
                List.of(),
                null,
                List.of(new Effect.AddStatus(EffectTarget.SELF, "defending"))));
    }
}
