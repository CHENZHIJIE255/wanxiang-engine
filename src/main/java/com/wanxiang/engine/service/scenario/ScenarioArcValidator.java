package com.wanxiang.engine.service.scenario;

import com.wanxiang.engine.scenario.ArcDef;
import com.wanxiang.engine.scenario.ValidationCode;
import com.wanxiang.engine.scenario.ScenarioPackage;
import com.wanxiang.engine.service.scenario.ScenarioValidationSupport.Collector;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.wanxiang.engine.service.scenario.ScenarioValidationSupport.*;

/** 剧本结构化校验：支线节点、选项、结局规则、线索与威胁。 */
final class ScenarioArcValidator {

    private ScenarioArcValidator() {}

    static Set<String> validateArcs(ScenarioPackage pkg, String startArc, Collector c) {
        Set<String> arcIds = new LinkedHashSet<>();
        Set<String> allNodeIds = new LinkedHashSet<>();
        Set<String> allClueIds = new LinkedHashSet<>();
        for (ScenarioPackage.ArcEntry entry : pkg.getArcs()) {
            ArcDef arc = entry.getArc();
            String dirName = entry.getDir().getFileName().toString();
            String arcPath = "arcs/" + dirName + "/arc.json";
            String arcId = trim(arc.getId());
            if (!checkRequired(c, ArcDef.class, "id", arc.getId(), arcPath, "id",
                    "arc.json is missing id: " + dirName)) {
                continue;
            }
            checkId(c, ArcDef.class, "id", arcId, "arc", arcPath, "id");
            if (!arcIds.add(arcId)) c.issue(ValidationCode.DUPLICATE_ARC, arcPath, "id", "Duplicate arc ID: " + arcId);
            checkAllowed(c, ArcDef.class, "kind", arc.getKind(), "MAIN", arcPath, "kind", "支线「" + arcId + "」kind");
            checkRequired(c, ArcDef.class, "title", arc.getTitle(), arcPath, "title",
                    "Arc \"" + arcId + "\" is missing title");

            Set<String> arcNodeIds = new LinkedHashSet<>();
            if (checkRequiredPresent(c, ArcDef.class, "nodes", arc.getNodes() != null && !arc.getNodes().isEmpty(),
                    arcPath, "nodes", "Arc \"" + arcId + "\" requires at least 1 node")) {
                Set<Integer> ords = new LinkedHashSet<>();
                Map<String, ArcDef.NodeDef> nodeById = new LinkedHashMap<>();
                for (int i = 0; i < arc.getNodes().size(); i++) {
                    ArcDef.NodeDef n = arc.getNodes().get(i);
                    String np = "nodes[" + i + "]";
                    String nid = trim(n.getId());
                    if (!checkRequired(c, ArcDef.NodeDef.class, "id", n.getId(), arcPath, np + ".id",
                            "Arc \"" + arcId + "\" has a node without id")) {
                        continue;
                    }
                    checkId(c, ArcDef.NodeDef.class, "id", nid, "node", arcPath, np + ".id");
                    if (!arcNodeIds.add(nid) || !allNodeIds.add(nid)) {
                        c.issue(ValidationCode.DUPLICATE_NODE, arcPath, np + ".id", "Duplicate node ID: " + nid);
                    }
                    nodeById.put(nid, n);
                    if (checkRequiredPresent(c, ArcDef.NodeDef.class, "ord", n.getOrd() > 0, arcPath, np + ".ord",
                            "Node \"" + nid + "\" ord must be a positive integer")) {
                        if (!ords.add(n.getOrd())) {
                            c.issue(ValidationCode.NODE_DUPLICATE_ORD, arcPath, np + ".ord",
                                    "Node \"" + nid + "\" has duplicate ord: " + n.getOrd());
                        }
                    }
                    checkRequired(c, ArcDef.NodeDef.class, "scene", n.getScene(), arcPath, np + ".scene",
                            "Node \"" + nid + "\" is missing scene");
                    if (checkRequiredPresent(c, ArcDef.NodeDef.class, "options", n.getOptions() != null && !n.getOptions().isEmpty(),
                            arcPath, np + ".options", "Node \"" + nid + "\" requires at least 1 option")) {
                        for (int j = 0; j < n.getOptions().size(); j++) {
                            ArcDef.OptionDef o = n.getOptions().get(j);
                            String op = np + ".options[" + j + "]";
                            if (o == null) {
                                c.issue(ValidationCode.OPTION_MISSING_TEXT, arcPath, op + ".text",
                                        "Node \"" + nid + "\" has an option without text");
                            } else if (!checkRequired(c, ArcDef.OptionDef.class, "text", o.getText(), arcPath, op + ".text",
                                    "Node \"" + nid + "\" has an option without text")) {
                                // missing text already emitted
                            } else {
                                checkAllowedMessage(c, ArcDef.OptionDef.class, "kind", o.getKind(), "talk", arcPath, op + ".kind",
                                        "Node \"" + nid + "\" has invalid option kind: " + o.getKind());
                            }
                        }
                    }
                    boolean hasAdvance = (n.getAdvanceAnyFlags() != null && !n.getAdvanceAnyFlags().isEmpty())
                            || (n.getAdvanceOnLocation() != null && !n.getAdvanceOnLocation().isEmpty())
                            || (n.getAdvanceAnyKeywords() != null && !n.getAdvanceAnyKeywords().isEmpty());
                    if (!hasAdvance) {
                        c.issue(ValidationCode.NODE_ADVANCE_MISSING, arcPath, np + ".advanceAnyFlags",
                                "Node \"" + nid + "\" has no advance condition; progression relies on model judgment");
                    }
                }
                // 线索关联节点是否有任何推进条件：仅作提示，便于编辑器检查可发现性
                if (arc.getClues() != null) {
                    for (int j = 0; j < arc.getClues().size(); j++) {
                        ArcDef.ClueDef cl = arc.getClues().get(j);
                        ArcDef.NodeDef owner = nodeById.get(trim(cl.getNodeId()));
                        if (owner != null) {
                            boolean hasAdvance = (owner.getAdvanceAnyFlags() != null && !owner.getAdvanceAnyFlags().isEmpty())
                                    || (owner.getAdvanceOnLocation() != null && !owner.getAdvanceOnLocation().isEmpty())
                                    || (owner.getAdvanceAnyKeywords() != null && !owner.getAdvanceAnyKeywords().isEmpty());
                            if (!hasAdvance) {
                                c.issue(ValidationCode.CLUE_NODE_UNREACHABLE_HINT, arcPath, "clues[" + j + "].nodeId",
                                        "Clue \"" + trim(cl.getId()) + "\" is attached to node \"" + trim(owner.getId())
                                                + "\" which has no advance condition");
                            }
                        }
                    }
                }
            }

            Set<String> endingIds = new LinkedHashSet<>();
            if (arc.getEndings() != null) {
                for (int i = 0; i < arc.getEndings().size(); i++) {
                    ArcDef.EndingDef e = arc.getEndings().get(i);
                    String ep = "endings[" + i + "]";
                    String eid = trim(e.getId());
                    if (!checkRequired(c, ArcDef.EndingDef.class, "id", e.getId(), arcPath, ep + ".id",
                            "Arc \"" + arcId + "\" has an ending without id")) {
                        continue;
                    }
                    if (!endingIds.add(eid)) c.issue(ValidationCode.DUPLICATE_ENDING, arcPath, ep + ".id", "Duplicate ending ID: " + eid);
                    checkRequired(c, ArcDef.EndingDef.class, "text", e.getText(), arcPath, ep + ".text",
                            "Ending \"" + eid + "\" is missing text");
                    checkRequiredPresent(c, ArcDef.EndingDef.class, "rules", e.getRules() != null && !e.getRules().isEmpty(),
                            arcPath, ep + ".rules", "Ending \"" + eid + "\" requires at least 1 rule");
                    if (e.getRules() != null) {
                        for (int j = 0; j < e.getRules().size(); j++) {
                            ArcDef.EndingRuleDef rule = e.getRules().get(j);
                            if (rule == null) continue;
                            String rp = ep + ".rules[" + j + "]";
                            boolean hasPrimitive = rule.getFlag() != null || rule.getNpc() != null || rule.getThreat() != null;
                            if (!hasPrimitive) {
                                c.issue(ValidationCode.ENDING_INVALID_RULE, arcPath, rp,
                                        "Ending \"" + eid + "\" has an unrecognized rule (requires one of flag/npc/threat)");
                            }
                        }
                    }
                }
            }
            if (arc.getEndings() == null || arc.getEndings().isEmpty()) {
                c.issue(ValidationCode.ARC_ENDINGS_MISSING, arcPath, "endings", "Arc \"" + arcId + "\" has no endings");
            }

            if (arc.getClues() != null) {
                for (int i = 0; i < arc.getClues().size(); i++) {
                    ArcDef.ClueDef cl = arc.getClues().get(i);
                    String cp = "clues[" + i + "]";
                    String cid = trim(cl.getId());
                    if (!checkRequired(c, ArcDef.ClueDef.class, "id", cl.getId(), arcPath, cp + ".id",
                            "Arc \"" + arcId + "\" has a clue without id")) {
                        continue;
                    }
                    checkId(c, ArcDef.ClueDef.class, "id", cid, "clue", arcPath, cp + ".id");
                    if (!allClueIds.add(cid)) c.issue(ValidationCode.DUPLICATE_CLUE, arcPath, cp + ".id", "Duplicate clue ID: " + cid);
                    String nodeId = trim(cl.getNodeId());
                    if (checkRequired(c, ArcDef.ClueDef.class, "nodeId", cl.getNodeId(), arcPath, cp + ".nodeId",
                            "Clue \"" + cid + "\" references unknown node: " + nodeId)
                            && !arcNodeIds.contains(nodeId)) {
                        c.issue(ValidationCode.CLUE_UNKNOWN_NODE, arcPath, cp + ".nodeId",
                                "Clue \"" + cid + "\" references unknown node: " + nodeId);
                    }
                    String content = nz(cl.getContent());
                    checkRequired(c, ArcDef.ClueDef.class, "content", cl.getContent(), arcPath, cp + ".content",
                            "Clue \"" + cid + "\" is missing content");
                    checkMaxLength(c, ArcDef.ClueDef.class, "content", content, arcPath, cp + ".content",
                            "Clue \"" + cid + "\" content");
                }
            }

            if (arc.getThreats() != null) {
                for (int i = 0; i < arc.getThreats().size(); i++) {
                    ArcDef.ThreatDef t = arc.getThreats().get(i);
                    String tp = "threats[" + i + "]";
                    String tn = trim(t.getName());
                    if (!checkRequired(c, ArcDef.ThreatDef.class, "name", t.getName(), arcPath, tp + ".name",
                            "Arc \"" + arcId + "\" has a threat without name")) {
                        continue;
                    }
                    checkRequiredPresent(c, ArcDef.ThreatDef.class, "steps", t.getSteps() != null && !t.getSteps().isEmpty(),
                            arcPath, tp + ".steps", "Threat \"" + tn + "\" is missing steps");
                    if (t.getHoursPerStep() <= 0) {
                        c.issue(ValidationCode.THREAT_INVALID_HOURS, arcPath, tp + ".hoursPerStep",
                                "Threat \"" + tn + "\" hoursPerStep must be greater than 0");
                    }
                    if (t.getPlaces() != null && !t.getPlaces().isEmpty()
                            && t.getSteps() != null && t.getPlaces().size() != t.getSteps().size()) {
                        c.issue(ValidationCode.THREAT_PLACES_MISMATCH, arcPath, tp + ".places",
                                "Threat \"" + tn + "\" places must be empty or have the same length as steps");
                    }
                    String fail = trim(t.getFailOutcome());
                    if (!fail.isEmpty() && !endingIds.contains(fail)) {
                        c.issue(ValidationCode.THREAT_UNKNOWN_OUTCOME, arcPath, tp + ".failOutcome",
                                "Threat \"" + tn + "\" failOutcome references unknown ending: " + fail);
                    }
                }
            }
            if (arc.getThreats() == null || arc.getThreats().isEmpty()) {
                c.issue(ValidationCode.ARC_THREATS_MISSING, arcPath, "threats", "Arc \"" + arcId + "\" has no threats/time pressure");
            }
        }
        if (!startArc.isBlank() && !arcIds.contains(startArc)) {
            c.issue(ValidationCode.START_ARC_MISSING, "scenario.json", "startArc", "Start arc not found in arcs: " + startArc);
        }
        return allNodeIds;
    }
}
