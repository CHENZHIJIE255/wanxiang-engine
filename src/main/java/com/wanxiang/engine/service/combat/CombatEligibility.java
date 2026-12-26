package com.wanxiang.engine.service.combat;

import com.wanxiang.engine.domain.actor.ActorCombatProfile;
import com.wanxiang.engine.domain.combat.CombatEndEvaluator;
import com.wanxiang.engine.domain.combat.CombatantState;
import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.service.read.ActorView;
import com.wanxiang.engine.service.state.SaveStateData;

import java.util.Map;

/** 战斗参与者资格判定：不在 captured/dead/left，HP>0 且无终局状态。 */
public final class CombatEligibility {

    private CombatEligibility() {
    }

    public static boolean isActiveCombatant(SaveState st, ActorView actor) {
        if (st == null || actor == null) return false;
        Map<String, Object> npcStatus = SaveStateData.of(st).npcStatus();
        Object status = npcStatus.get(actor.name());
        if ("captured".equals(status) || "dead".equals(status) || "left".equals(status)) return false;
        ActorCombatProfile profile = actor.data().combatProfile();
        CombatantState probe = new CombatantState(actor.id(), actor.name(), "probe",
                profile.currentHp(), profile.maxHp(), profile.statusIds());
        return CombatEndEvaluator.isActive(probe);
    }
}
