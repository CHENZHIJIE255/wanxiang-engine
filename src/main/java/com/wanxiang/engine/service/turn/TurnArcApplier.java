package com.wanxiang.engine.service.turn;

import com.fasterxml.jackson.databind.JsonNode;
import com.wanxiang.engine.domain.actor.Actor;
import com.wanxiang.engine.entity.ActorKind;
import com.wanxiang.engine.entity.ArcClue;
import com.wanxiang.engine.entity.ArcNode;
import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.repo.ArcClueRepo;
import com.wanxiang.engine.repo.ArcNodeRepo;
import com.wanxiang.engine.repo.ArcRepo;
import com.wanxiang.engine.service.EndingResolver;
import com.wanxiang.engine.service.RegionHierarchy;
import com.wanxiang.engine.service.state.SaveStateData;
import com.wanxiang.engine.service.store.ActorStore;
import com.wanxiang.engine.service.WorldIntentService;
import com.wanxiang.engine.service.prompt.PromptLabels;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

/** 回合主线推进：节点/结局判定、线索解锁、反派威胁与意图推进。 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TurnArcApplier {

    private final ArcNodeRepo arcNodeRepo;
    private final ArcClueRepo arcClueRepo;
    private final ArcRepo arcRepo;
    private final ActorStore actorStore;
    private final EndingResolver endingResolver;
    private final WorldIntentService worldIntentService;

    public String advanceArcAndThreats(SaveState st, JsonNode deltas, String evidence, int minutes) {
        SaveStateData data = SaveStateData.of(st);
        String arcId = data.activeArc();
        int ord = data.nodeOrd();
        List<ArcNode> nodes = arcNodeRepo.findByArcIdOrderByOrdAsc(arcId);
        // 结局只由引擎按状态推导（记录员只记账，不能直接判结局）
        String ending = endingResolver.deriveEnding(arcId, st);
        ArcNode curNode = ord < nodes.size() ? nodes.get(ord) : null;
        boolean advance = deltas.path("advance").asBoolean(false);
        if (!advance && nodeShouldAutoAdvance(curNode, st, evidence)) {
            advance = true;
            log.info(PromptLabels.get("turn_pipeline.053"), curNode == null ? "?" : curNode.getId());
        }
        boolean lastNode = ord + 1 >= nodes.size();
        if (ending != null) {
            arcRepo.findById(arcId).ifPresent(a -> { a.setStatus("DONE"); arcRepo.save(a); });
            data.ending(ending);
            // 结局已出：节点进度同步到最后一节，避免状态/提示仍停在旧节点
            if (!nodes.isEmpty()) data.nodeOrd(Math.max(ord, nodes.size() - 1));
        } else if (!lastNode && advance) {
            data.nodeOrd(ord + 1);
        }
        unlockNodeClues(arcId, st);
        // 反派自主推进（每回合按时钟走，不依赖玩家是否与他们交互）
        worldIntentService.advanceThreats(st, minutes);
        worldIntentService.advanceIntents(st, minutes);
        if (ending == null && data.ending() != null) ending = data.ending();
        return ending;
    }

    /**
     * 数据驱动节点推进（避免模型忘记写 advance=true 就永远卡在旧节点）：
     * - trigger.advanceAnyFlags：任一 flag 为 true
     * - trigger.advanceOnLocation：当前地点文本包含任一关键词（或等于地区 id）
     * - trigger.advanceAnyKeywords：本回合叙事/facts/事件中出现任一完成关键词
     */
    private boolean nodeShouldAutoAdvance(ArcNode node, SaveState st, String evidence) {
        if (node == null || node.getTrigger() == null) return false;
        Map<String, Object> trig = node.getTrigger();
        if (trig.get("advanceAnyFlags") instanceof List<?> keys && !keys.isEmpty()) {
            Map<String, Object> flags = SaveStateData.of(st).flags();
            for (Object k : keys) {
                Object v = flags.get(String.valueOf(k));
                if (Boolean.TRUE.equals(v) || "true".equalsIgnoreCase(String.valueOf(v))) return true;
            }
        }
        if (trig.get("advanceOnLocation") instanceof List<?> locs && !locs.isEmpty()) {
            List<Actor> regions = actorStore.findByKind(ActorKind.REGION);
            for (Object k : locs) {
                String token = String.valueOf(k);
                if (!token.isBlank() && RegionHierarchy.locationMatches(st, token, regions)) return true;
            }
        }
        if (trig.get("advanceAnyKeywords") instanceof List<?> kws && !kws.isEmpty() && evidence != null) {
            for (Object k : kws) {
                String kw = String.valueOf(k);
                if (!kw.isBlank() && containsPositiveKeyword(evidence, kw)) return true;
            }
        }
        return false;
    }

    /** 关键词命中时排除同一分句里的否定用法（例如“没有开枪”“先别动手”不算完成） */
    private static boolean containsPositiveKeyword(String evidence, String keyword) {
        int idx = 0;
        while ((idx = evidence.indexOf(keyword, idx)) >= 0) {
            String before = evidence.substring(Math.max(0, idx - 12), idx);
            int cut = Math.max(Math.max(before.lastIndexOf('。'), before.lastIndexOf('；')), Math.max(before.lastIndexOf('，'), before.lastIndexOf('\n')));
            if (cut >= 0) before = before.substring(cut + 1);
            if (!before.matches(PromptLabels.get("turn_pipeline.054"))) return true;
            idx += keyword.length();
        }
        return false;
    }

    /** 解锁当前主线节点关联的线索。 */
    public void unlockNodeClues(String arcId, SaveState st) {
        int ord = SaveStateData.of(st).nodeOrd();
        List<ArcNode> nodes = arcNodeRepo.findByArcIdOrderByOrdAsc(arcId);
        if (ord >= nodes.size()) return;
        String nodeId = nodes.get(ord).getId();
        for (ArcClue c : arcClueRepo.findByArcId(arcId)) {
            if (!c.isUnlocked() && nodeId.equals(c.getNodeId())) { c.setUnlocked(true); arcClueRepo.save(c); }
        }
    }
}
