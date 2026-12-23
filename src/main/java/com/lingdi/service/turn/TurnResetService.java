package com.lingdi.service.turn;

import com.lingdi.entity.Actor;
import com.lingdi.entity.ActorKind;
import com.lingdi.entity.ArcClue;
import com.lingdi.entity.Belief;
import com.lingdi.entity.BeliefLayer;
import com.lingdi.entity.Control;
import com.lingdi.entity.SaveState;
import com.lingdi.entity.TruthValue;
import com.lingdi.repo.ActorRepo;
import com.lingdi.repo.ArcClueRepo;
import com.lingdi.repo.ArcRepo;
import com.lingdi.repo.AttitudeRepo;
import com.lingdi.repo.BeliefRepo;
import com.lingdi.repo.EventActorRepo;
import com.lingdi.repo.EventRepo;
import com.lingdi.repo.MemoryRepo;
import com.lingdi.repo.SaveRepo;
import com.lingdi.service.IdGen;
import com.lingdi.service.TransientActorService;
import com.lingdi.service.knowledge.KnowledgeService;
import com.lingdi.service.prompt.PromptAuditService;
import com.lingdi.service.secret.SecretExposureService;
import com.lingdi.service.secret.SecretStateStore;
import com.lingdi.service.state.SaveStateData;
import com.lingdi.service.state.SaveStateSchema;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 重置当前局：清空动态状态表并恢复入口时刻、初始物品/信念/关系与运行时文件。 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TurnResetService {

    private final SaveRepo saveRepo;
    private final EventActorRepo eventActorRepo;
    private final MemoryRepo memoryRepo;
    private final EventRepo eventRepo;
    private final AttitudeRepo attitudeRepo;
    private final BeliefRepo beliefRepo;
    private final ArcRepo arcRepo;
    private final ArcClueRepo arcClueRepo;
    private final ActorRepo actorRepo;
    private final IdGen idGen;
    private final TransientActorService transientActorService;
    private final SecretStateStore secretStateStore;
    private final SecretExposureService secretExposureService;
    private final PromptAuditService promptAuditService;
    private final KnowledgeService knowledgeService;
    private final TurnApplyService turnApplyService;

    public Map<String, Object> resetBody() {
        eventActorRepo.deleteAll();
        memoryRepo.deleteAll();
        eventRepo.deleteAll();
        attitudeRepo.deleteAll();
        SaveState st = saveRepo.findById(TurnPipeline.SLOT).orElseThrow(() -> new IllegalStateException("No save found"));
        SaveStateSchema.normalize(st);
        SaveStateData data = SaveStateData.of(st);
        st.setDay(data.entryDay(1));
        st.setHour(data.entryHour(8));
        st.setMinute(data.entryMinute(0));
        String entryLocation = data.entryLocation();
        st.setLocationId(entryLocation != null ? entryLocation : st.getLocationId());
        data.nodeOrd(0);
        data.turnNo(0);
        data.flags(new LinkedHashMap<>());
        data.inventory(data.initialInventory());
        data.anchorsFired(List.of());
        // 清理回合动态状态与旧版 followers/followersDefault 残留（随行状态统一走 partyStatus）
        data.clearRuntimeStateForReset();
        secretStateStore.clearAll(st);
        // 重开本局：已探索地区图鉴重置为初始地点及其上级地区
        data.visitedRegions(List.of());
        List<Actor> resetRegions = actorRepo.findByKind(ActorKind.REGION);
        Actor resetRegion = st.getLocationId() == null ? null : resetRegions.stream()
                .filter(r -> st.getLocationId().equals(r.getId())).findFirst().orElse(null);
        if (resetRegion != null) turnApplyService.recordVisitedRegion(st, resetRegion, resetRegions);
        resetRuntimeArtifacts();
        restoreInitialBeliefs(st);
        for (Actor a : actorRepo.findAll()) {
            if (a.getKind() == ActorKind.INDIVIDUAL) knowledgeServiceRestoreInitialRelations(a);
        }
        String arcId = data.activeArc();
        arcRepo.findById(arcId).ifPresent(a -> { a.setStatus("ACTIVE"); arcRepo.save(a); });
        for (ArcClue c : arcClueRepo.findByArcId(arcId)) { if (c.isUnlocked()) { c.setUnlocked(false); arcClueRepo.save(c); } }
        for (Actor a : actorRepo.findAll()) {
            if (a.getKind() == ActorKind.INDIVIDUAL && a.getControl() == Control.AI && transientActorService.isTransient(a)) actorRepo.delete(a);
        }
        saveRepo.save(st);
        return Map.of("reset", true);
    }

    /** 清理当前局的秘密运行时文件与 prompt 审计（reset / 剧本导入成功时调用） */
    public void resetRuntimeArtifacts() {
        secretExposureService.resetRuntimeFiles();
        promptAuditService.reset();
    }

    private void knowledgeServiceRestoreInitialRelations(Actor actor) {
        if (knowledgeService == null) return;
        knowledgeService.restoreInitialRelations(actor);
    }

    /** 重置信念表到剧本初始快照（清掉上一局“亲历”新增/修改的信念） */
    private void restoreInitialBeliefs(SaveState st) {
        SaveStateData data = SaveStateData.of(st);
        if (!data.hasInitialBeliefs()) return;
        beliefRepo.deleteAll();
        for (Map<String, Object> m : data.initialBeliefs()) {
            String holderId = m.get("holderId") == null ? "" : String.valueOf(m.get("holderId"));
            String text = m.get("text") == null ? "" : String.valueOf(m.get("text"));
            if (holderId.isBlank() || text.isBlank()) continue;
            Object layerObj = m.get("layer");
            BeliefLayer layer;
            try { layer = BeliefLayer.valueOf(layerObj == null ? "CURRENT" : String.valueOf(layerObj)); }
            catch (Exception e) { layer = BeliefLayer.CURRENT; }
            Object truthObj = m.get("truthValue");
            TruthValue tv;
            try { tv = TruthValue.valueOf(truthObj == null ? "UNKNOWN" : String.valueOf(truthObj)); }
            catch (Exception e) { tv = TruthValue.UNKNOWN; }
            double cert = m.get("certainty") instanceof Number n ? n.doubleValue() : 0.7;
            String source = m.get("source") == null ? null : String.valueOf(m.get("source"));
            boolean falsifiable = !(m.get("falsifiable") instanceof Boolean f) || f;
            beliefRepo.save(Belief.builder().id(idGen.next("b")).holderId(holderId).text(text)
                    .layer(layer).certainty(cert).truthValue(tv).source(source).falsifiable(falsifiable).build());
        }
    }
}
