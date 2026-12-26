package com.wanxiang.engine.domain.combat;

/** 行动效果；公式由规则 DSL 编译/求值，骰子仍由服务端 RNG 产生。 */
public sealed interface Effect permits Effect.Damage, Effect.Heal, Effect.AddStatus, Effect.RemoveStatus {

    record Damage(EffectTarget target, String formula) implements Effect {
        public Damage {
            target = target == null ? EffectTarget.TARGET : target;
            if (formula == null || formula.isBlank()) throw new IllegalArgumentException("damage formula is required");
            formula = formula.trim();
        }
    }

    record Heal(EffectTarget target, String formula) implements Effect {
        public Heal {
            target = target == null ? EffectTarget.SELF : target;
            if (formula == null || formula.isBlank()) throw new IllegalArgumentException("heal formula is required");
            formula = formula.trim();
        }
    }

    record AddStatus(EffectTarget target, String statusId) implements Effect {
        public AddStatus {
            target = target == null ? EffectTarget.TARGET : target;
            statusId = Requirement.requireStatus(statusId);
        }
    }

    record RemoveStatus(EffectTarget target, String statusId) implements Effect {
        public RemoveStatus {
            target = target == null ? EffectTarget.TARGET : target;
            statusId = Requirement.requireStatus(statusId);
        }
    }
}
