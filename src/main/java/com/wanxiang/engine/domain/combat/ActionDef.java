package com.wanxiang.engine.domain.combat;

import java.util.List;

/** 数据驱动行动定义：引擎只认 requirements/check/effects，不写死武器或战斗类型。 */
public record ActionDef(
        String id,
        String name,
        ActionTargetMode targetMode,
        List<Requirement> requirements,
        CheckSpec check,
        List<Effect> effects
) {
    public ActionDef {
        if (id == null || id.isBlank()) throw new IllegalArgumentException("action id is required");
        id = id.trim();
        if (name == null || name.isBlank()) name = id;
        else name = name.trim();
        targetMode = targetMode == null ? ActionTargetMode.SELF : targetMode;
        requirements = requirements == null ? List.of() : List.copyOf(requirements);
        effects = effects == null ? List.of() : List.copyOf(effects);
    }
}
