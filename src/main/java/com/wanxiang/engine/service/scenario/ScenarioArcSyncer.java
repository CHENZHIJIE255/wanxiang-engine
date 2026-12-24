package com.wanxiang.engine.service.scenario;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanxiang.engine.domain.shared.*;
import com.wanxiang.engine.domain.arc.Arc;
import com.wanxiang.engine.domain.arc.ArcNode;
import com.wanxiang.engine.domain.arc.ArcClue;
import com.wanxiang.engine.scenario.ArcDef;
import com.wanxiang.engine.scenario.ScenarioFileLimits;
import com.wanxiang.engine.scenario.ScenarioPackage;
import com.wanxiang.engine.service.store.ArcStore;
import com.wanxiang.engine.service.store.FileStore;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** 剧本静态同步：支线、节点、线索与触发条件，保留已有的发布状态与线索解锁状态。 */
@Service
@RequiredArgsConstructor
class ScenarioArcSyncer {

    private final ObjectMapper om;
    private final ArcStore arcStore;
    private final FileStore fileStore;

    void syncArcs(List<ScenarioPackage.ArcEntry> arcEntries) throws Exception {
        Set<String> arcIds = new LinkedHashSet<>();
        Set<String> nodeIds = new LinkedHashSet<>();
        Set<String> clueIds = new LinkedHashSet<>();
        if (arcEntries != null) {
            for (ScenarioPackage.ArcEntry entry : arcEntries) {
                ArcDef def = entry.getArc();
                Path dir = entry.getDir();
                String arcId = trim(def.getId());
                if (arcId.isEmpty()) continue;
                if (!arcIds.add(arcId)) throw new IllegalArgumentException("Duplicate arc ID: " + arcId);
                Path causeFile = dir.resolve("cause.md");
                Path truthFile = dir.resolve("truth.md");
                String cause = fileStore.isRegularFile(causeFile)
                        ? ScenarioFileLimits.readText(fileStore, causeFile, "arc " + arcId + " cause.md")
                        : (def.getCause() == null ? "—" : def.getCause());
                String truth = fileStore.isRegularFile(truthFile)
                        ? ScenarioFileLimits.readText(fileStore, truthFile, "arc " + arcId + " truth.md")
                        : (def.getTruth() == null ? "—" : def.getTruth());

                Arc arc = arcStore.findArcById(arcId).orElse(null);
                String status = arc != null && arc.getStatus() != null ? arc.getStatus()
                        : defaultIfBlank(def.getStatus(), "ACTIVE");
                Map<String, Object> data = arc != null && arc.getData() != null ? new HashMap<>(arc.getData()) : new HashMap<>();
                data.put("endings", om.convertValue(def.getEndings() == null ? List.of() : def.getEndings(), List.class));
                data.put("threats", om.convertValue(def.getThreats() == null ? List.of() : def.getThreats(), List.class));
                if (arc == null) arc = Arc.builder().id(arcId).status(status).data(data).build();
                arc.setKind(ArcKind.valueOf(defaultIfBlank(def.getKind(), "SIDEQUEST")));
                arc.setTitle(nz(def.getTitle()));
                arc.setCause(cause);
                arc.setTruth(truth);
                arc.setWindowFromHour(def.getWindowFromHour());
                arc.setWindowToHour(def.getWindowToHour());
                arc.setStatus(status);
                arc.setData(data);
                arcStore.saveArc(arc);

                if (def.getNodes() != null) {
                    for (ArcDef.NodeDef n : def.getNodes()) {
                        String nodeId = trim(n.getId());
                        if (nodeId.isEmpty()) continue;
                        if (!nodeIds.add(nodeId)) throw new IllegalArgumentException("Duplicate node ID: " + nodeId);
                        ArcNode node = arcStore.findNodeById(nodeId).orElse(null);
                        if (node != null && !arcId.equals(node.getArcId())) {
                            throw new IllegalArgumentException("Node ID conflict: " + nodeId + " already belongs to arc " + node.getArcId());
                        }
                        Map<String, Object> trig = new HashMap<>();
                        if (notBlank(n.getGoal())) trig.put("goal", n.getGoal());
                        if (n.getAdvanceAnyFlags() != null && !n.getAdvanceAnyFlags().isEmpty())
                            trig.put("advanceAnyFlags", n.getAdvanceAnyFlags());
                        if (n.getAdvanceOnLocation() != null && !n.getAdvanceOnLocation().isEmpty())
                            trig.put("advanceOnLocation", n.getAdvanceOnLocation());
                        if (n.getAdvanceAnyKeywords() != null && !n.getAdvanceAnyKeywords().isEmpty())
                            trig.put("advanceAnyKeywords", n.getAdvanceAnyKeywords());
                        if (node == null) node = ArcNode.builder().id(nodeId).build();
                        node.setArcId(arcId);
                        node.setOrd(n.getOrd());
                        node.setScene(nz(n.getScene()));
                        node.setRaw(n.getOptions() != null && !n.getOptions().isEmpty() ? om.writeValueAsString(n.getOptions()) : null);
                        node.setTrigger(trig);
                        arcStore.saveNode(node);
                    }
                }
                if (def.getClues() != null) {
                    for (ArcDef.ClueDef c : def.getClues()) {
                        String cid = trim(c.getId());
                        if (cid.isEmpty()) continue;
                        if (!clueIds.add(cid)) throw new IllegalArgumentException("Duplicate clue ID: " + cid);
                        ArcClue clue = arcStore.findClueById(cid).orElse(null);
                        if (clue != null && !arcId.equals(clue.getArcId())) {
                            throw new IllegalArgumentException("Clue ID conflict: " + cid + " already belongs to arc " + clue.getArcId());
                        }
                        boolean unlocked = clue != null && clue.isUnlocked();
                        if (clue != null && !Objects.equals(clue.getNodeId(), c.getNodeId())) unlocked = false;
                        if (clue == null) clue = ArcClue.builder().id(cid).unlocked(false).build();
                        clue.setArcId(arcId);
                        clue.setNodeId(nz(c.getNodeId()));
                        clue.setContent(nz(c.getContent()));
                        clue.setUnlocked(unlocked);
                        arcStore.saveClue(clue);
                    }
                }
            }
        }
        for (ArcNode n : arcStore.findAllNodes()) if (!nodeIds.contains(n.getId())) arcStore.deleteNode(n);
        for (ArcClue c : arcStore.findAllClues()) if (!clueIds.contains(c.getId())) arcStore.deleteClue(c);
        for (Arc a : arcStore.findAllArcs()) if (!arcIds.contains(a.getId())) arcStore.deleteArc(a);
    }

    private static String trim(String s) {
        return s == null ? "" : s.trim();
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }

    private static boolean notBlank(String s) {
        return s != null && !s.isBlank();
    }

    private static String defaultIfBlank(String s, String def) {
        return s == null || s.isBlank() ? def : s;
    }
}
