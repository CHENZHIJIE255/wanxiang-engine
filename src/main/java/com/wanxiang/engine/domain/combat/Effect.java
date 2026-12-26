package com.wanxiang.engine.domain.combat;

import com.wanxiang.engine.domain.rules.DiceExpression;

/** 行动效果；公式由白名单 DiceExpression 解析并交给服务端 RNG。 */
public sealed interface Effect permits Effect.Damage, Effect.Heal, Effect.AddStatus, Effect.RemoveStatus {

    record Damage(EffectTarget target, String formula) implements Effect {
        public Damage {
            target = target == null ? EffectTarget.TARGET : target;
            formula = DiceExpression.parse(formula).formula();
        }
    }

    record Heal(EffectTarget target, String formula) implements Effect {
        public Heal {
            target = target == null ? EffectTarget.SELF : target;
            formula = DiceExpression.parse(formula).formula();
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
