package com.wanxiang.engine.service.combat;

import com.wanxiang.engine.domain.actor.Actor;
import com.wanxiang.engine.domain.actor.ActorCombatProfile;
import com.wanxiang.engine.domain.combat.CombatActionRequest;
import com.wanxiang.engine.domain.combat.CombatCandidates;
import com.wanxiang.engine.domain.combat.CombatEndEvaluator;
import com.wanxiang.engine.domain.combat.CombatJoinProposal;
import com.wanxiang.engine.domain.combat.CombatLegalAction;
import com.wanxiang.engine.domain.combat.CombatLegalActions;
import com.wanxiang.engine.domain.combat.CombatMemoryDraft;
import com.wanxiang.engine.domain.combat.CombatOutcome;
import com.wanxiang.engine.domain.combat.CombatStartProposal;
import com.wanxiang.engine.domain.combat.CombatState;
import com.wanxiang.engine.domain.combat.CombatantSetup;
import com.wanxiang.engine.domain.combat.CombatantState;
import com.wanxiang.engine.domain.combat.JoinCombatCommand;
import com.wanxiang.engine.domain.combat.StatBlock;
import com.wanxiang.engine.domain.shared.ActorKind;
import com.wanxiang.engine.domain.state.GameMode;
import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.service.IdGen;
import com.wanxiang.engine.service.session.GameSessionService;
import com.wanxiang.engine.service.state.ActorData;
import com.wanxiang.engine.service.state.SaveStateData;
import com.wanxiang.engine.service.store.ActorStore;
import com.wanxiang.engine.service.store.SaveStateStore;
import com.wanxiang.engine.service.turn.TurnPipeline;
import com.wanxiang.engine.service.turn.TurnSnapshotService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** 战斗循环门面：从角色长期状态创建 encounter，提交行动，结束并写回 HP/状态。 */
@Service
@RequiredArgsConstructor
public class CombatLoopService {

    private final ActorStore actorStore;
    private final SaveStateStore saveStateStore;
    private final GameSessionService gameSessionService;
    private final CombatCommitService combatCommitService;
    private final CombatActionResolver actionResolver;
    private final CombatAiService aiService;
    private final CombatCandidateService candidateService;
    private final CombatMemoryService memoryService;
    private final TurnSnapshotService snapshotService;
    private final IdGen idGen;

    /** 当前活动战斗状态；非 COMBAT 模式返回 empty。 */
    public Optional<CombatState> currentCombatState() {
        SaveState st = saveStateStore.find(TurnPipeline.SLOT)
                .orElseThrow(() -> new IllegalStateException("No save found; start or import a scenario first"));
        SaveStateData data = SaveStateData.of(st);
        if (data.gameSession().mode() != GameMode.COMBAT) return Optional.empty();
        return Optional.ofNullable(data.combatState());
    }

    /** 手动发起战斗候选列表（在场/已知同地区且可行动）。 */
    public CombatCandidates candidates() {
        return candidateService.list();
    }

    /** 玩家/AI 发起战斗：校验提案参与者后进入 COMBAT，不推进外层 turnNo。 */
    public CombatState startCombat(CombatStartProposal proposal) {
        if (proposal == null) throw new IllegalArgumentException("Combat start proposal is required");
        CombatState state = startCombat(proposal.toSetups());
        return state;
    }

    public CombatState startCombat(List<CombatantSetup> setups) {
        if (setups == null || setups.size() < 2) {
            throw new IllegalArgumentException("At least two combatants are required");
        }
        Set<String> seenActors = new LinkedHashSet<>();
        Set<String> sides = new LinkedHashSet<>();
        List<String> turnOrder = new ArrayList<>();
        List<CombatantState> combatants = new ArrayList<>();
        for (CombatantSetup setup : setups) {
            if (setup == null) throw new IllegalArgumentException("Combatant setup is required");
            if (!seenActors.add(setup.actorId())) {
                throw new IllegalArgumentException("Duplicate combatant: " + setup.actorId());
            }
            CombatantState combatant = buildCombatant(setup.actorId(), setup.side());
            sides.add(setup.side());
            turnOrder.add(combatant.actorId());
            combatants.add(combatant);
        }
        if (sides.size() < 2) {
            throw new IllegalArgumentException("At least two sides are required");
        }
        CombatState state = new CombatState(
                idGen.next("enc"), 1, turnOrder, 0, combatants, 0, 0L, List.of());
        gameSessionService.startCombat(state);
        return state;
    }

    /** 中途加入当前战斗：从长期状态构建战斗者并追加到 turnOrder 末尾，不推进 round/turnNo。 */
    public CombatState joinCombat(CombatJoinProposal proposal, long expectedRevision) {
        if (proposal == null) throw new IllegalArgumentException("Combat join proposal is required");
        CombatantState combatant = buildCombatant(proposal.actorId(), proposal.side());
        return combatCommitService.execute(new JoinCombatCommand(combatant), expectedRevision);
    }

    public CombatState submitAction(CombatActionRequest request, long expectedRevision) {
        return combatCommitService.submitAction(request, expectedRevision);
    }

    /** 当前行动者的合法动作/目标列表；不在战斗中或战斗已结束时返回 empty。 */
    public Optional<CombatLegalActions> legalActions() {
        Optional<CombatState> combat = currentCombatState();
        if (combat.isEmpty()) return Optional.empty();
        CombatState state = combat.get();
        List<CombatLegalAction> actions = actionResolver.legalActions(state);
        if (state.turnOrder().isEmpty()) return Optional.empty();
        String actorId = state.turnOrder().get(state.activeTurnIndex());
        return Optional.of(new CombatLegalActions(actorId, actions));
    }

    /** AI 从合法动作/目标中选择并提交一次行动（可选 LLM 在事务外选，失败回退确定性）；不推进外层 turnNo。 */
    public CombatState autoAction(long expectedRevision) {
        SaveState save = saveStateStore.find(TurnPipeline.SLOT)
                .orElseThrow(() -> new IllegalStateException("No save found; start or import a scenario first"));
        SaveStateData data = SaveStateData.of(save);
        if (data.gameSession().mode() != GameMode.COMBAT) throw new IllegalStateException("No active combat");
        CombatState current = data.combatState();
        if (current == null) throw new IllegalStateException("No active combat");
        if (current.revision() != expectedRevision) {
            throw new IllegalStateException("Stale combat revision: expected=" + expectedRevision
                    + ", current=" + current.revision());
        }
        // LLM 选择在事务外；提交仍有 revision 栅栏与 CombatActionResolver 二次硬校验。
        CombatActionRequest request = aiService.chooseAction(save, current);
        return submitAction(request, expectedRevision);
    }

    public CombatOutcome finishCombat(long expectedRevision) {
        CombatState current = currentCombatState()
                .orElseThrow(() -> new IllegalStateException("No active combat"));
        if (current.revision() != expectedRevision) {
            throw new IllegalStateException("Stale combat revision: expected=" + expectedRevision
                    + ", current=" + current.revision());
        }
        CombatOutcome predicted = CombatEndEvaluator.outcomeIfEnded(current)
                .orElseThrow(() -> new IllegalStateException("Combat has not ended yet"));
        SaveState save = saveStateStore.find(TurnPipeline.SLOT)
                .orElseThrow(() -> new IllegalStateException("No save found; start or import a scenario first"));
        // LLM 记忆精练在事务外进行（默认关闭；失败/超时自动回退确定性模板）；提交仍由 revision 栅栏兜底。
        List<CombatMemoryDraft> aiMemories = memoryService.generate(save, current, predicted);
        CombatOutcome outcome = combatCommitService.finishCombat(expectedRevision, aiMemories);
        snapshotService.captureCurrentSnapshot();
        return outcome;
    }

    private CombatantState buildCombatant(String actorId, String side) {
        Actor actor = actorStore.findById(actorId)
                .orElseThrow(() -> new IllegalArgumentException("Unknown combatant actor: " + actorId));
        if (actor.getKind() != null && actor.getKind() != ActorKind.INDIVIDUAL) {
            throw new IllegalArgumentException("Combatant must be an individual actor: " + actorId);
        }
        ActorData data = ActorData.of(actor);
        ActorCombatProfile profile = data.combatProfile();
        CombatantState combatant = new CombatantState(
                actor.getId(),
                actor.getName(),
                side,
                profile.currentHp(),
                profile.maxHp(),
                profile.statusIds(),
                new StatBlock(data.integerStats()));
        if (!CombatEndEvaluator.isActive(combatant)) {
            throw new IllegalStateException("Combatant cannot enter combat in current state: " + actor.getId());
        }
        return combatant;
    }

}
