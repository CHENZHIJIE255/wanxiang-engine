package com.wanxiang.engine.service.scenario;

import com.wanxiang.engine.scenario.ArcDef;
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
            if (arcId.isEmpty()) {
                c.error("arc_missing_id", arcPath, "id", "arc.json is missing id: " + dirName);
                continue;
            }
            checkId(arcId, "arc", arcPath, "id", c);
            if (!arcIds.add(arcId)) c.error("duplicate_arc", arcPath, "id", "Duplicate arc ID: " + arcId);
            checkEnum(arc.getKind(), List.of("MAIN", "SIDEQUEST", "DAILY"), "支线「" + arcId + "」kind",
                    arcPath, "kind", c);
            if (trim(arc.getTitle()).isEmpty()) {
                c.error("arc_missing_title", arcPath, "title", "Arc \"" + arcId + "\" is missing title");
            }

            Set<String> arcNodeIds = new LinkedHashSet<>();
            if (arc.getNodes() == null || arc.getNodes().isEmpty()) {
                c.error("arc_no_nodes", arcPath, "nodes", "Arc \"" + arcId + "\" requires at least 1 node");
            } else {
                Set<Integer> ords = new LinkedHashSet<>();
                Map<String, ArcDef.NodeDef> nodeById = new LinkedHashMap<>();
                for (int i = 0; i < arc.getNodes().size(); i++) {
                    ArcDef.NodeDef n = arc.getNodes().get(i);
                    String np = "nodes[" + i + "]";
                    String nid = trim(n.getId());
                    if (nid.isEmpty()) {
                        c.error("node_missing_id", arcPath, np + ".id", "Arc \"" + arcId + "\" has a node without id");
                        continue;
                    }
                    checkId(nid, "node", arcPath, np + ".id", c);
                    if (!arcNodeIds.add(nid) || !allNodeIds.add(nid)) {
                        c.error("duplicate_node", arcPath, np + ".id", "Duplicate node ID: " + nid);
                    }
                    nodeById.put(nid, n);
                    if (n.getOrd() <= 0) {
                        c.error("node_invalid_ord", arcPath, np + ".ord", "Node \"" + nid + "\" ord must be a positive integer");
                    } else if (!ords.add(n.getOrd())) {
                        c.error("node_duplicate_ord", arcPath, np + ".ord",
                                "Node \"" + nid + "\" has duplicate ord: " + n.getOrd());
                    }
                    if (trim(n.getScene()).isEmpty()) {
                        c.error("node_missing_scene", arcPath, np + ".scene", "Node \"" + nid + "\" is missing scene");
                    }
                    if (n.getOptions() == null || n.getOptions().isEmpty()) {
                        c.error("node_no_options", arcPath, np + ".options", "Node \"" + nid + "\" requires at least 1 option");
                    } else {
                        for (int j = 0; j < n.getOptions().size(); j++) {
                            ArcDef.OptionDef o = n.getOptions().get(j);
                            String op = np + ".options[" + j + "]";
                            if (o == null || trim(o.getText()).isEmpty()) {
                                c.error("option_missing_text", arcPath, op + ".text",
                                        "Node \"" + nid + "\" has an option without text");
                            } else if (!List.of("talk", "investigate", "push", "risk").contains(o.getKind())) {
                                c.error("option_invalid_kind", arcPath, op + ".kind",
                                        "Node \"" + nid + "\" has invalid option kind: " + o.getKind());
                            }
                        }
                    }
                    boolean hasAdvance = (n.getAdvanceAnyFlags() != null && !n.getAdvanceAnyFlags().isEmpty())
                            || (n.getAdvanceOnLocation() != null && !n.getAdvanceOnLocation().isEmpty())
                            || (n.getAdvanceAnyKeywords() != null && !n.getAdvanceAnyKeywords().isEmpty());
                    if (!hasAdvance) {
                        c.warn("node_advance_missing", arcPath, np + ".advanceAnyFlags",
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
                                c.warn("clue_node_unreachable_hint", arcPath, "clues[" + j + "].nodeId",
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
                    if (eid.isEmpty()) {
                        c.error("ending_missing_id", arcPath, ep + ".id", "Arc \"" + arcId + "\" has an ending without id");
                        continue;
                    }
                    if (!endingIds.add(eid)) c.error("duplicate_ending", arcPath, ep + ".id", "Duplicate ending ID: " + eid);
                    if (trim(e.getText()).isEmpty()) {
                        c.error("ending_missing_text", arcPath, ep + ".text", "Ending \"" + eid + "\" is missing text");
                    }
                    if (e.getRules() != null) {
                        for (int j = 0; j < e.getRules().size(); j++) {
                            Map<String, Object> rule = e.getRules().get(j);
                            if (rule == null) continue;
                            String rp = ep + ".rules[" + j + "]";
                            boolean hasPrimitive = rule.get("flag") != null || rule.get("npc") != null || rule.get("threat") != null;
                            if (!hasPrimitive) {
                                c.error("ending_invalid_rule", arcPath, rp,
                                        "Ending \"" + eid + "\" has an unrecognized rule (requires one of flag/npc/threat)");
                            }
                            Object evAll = rule.get("evidenceAll");
                            if (evAll != null && !(evAll instanceof List<?>)) {
                                c.error("ending_invalid_rule_evidence", arcPath, rp + ".evidenceAll",
                                        "Ending \"" + eid + "\" rule evidenceAll must be an array");
                            }
                            Object evAny = rule.get("evidenceAny");
                            if (evAny != null && !(evAny instanceof List<?>) && !(evAny instanceof String)) {
                                c.error("ending_invalid_rule_evidence", arcPath, rp + ".evidenceAny",
                                        "Ending \"" + eid + "\" rule evidenceAny must be an array or string");
                            }
                        }
                    }
                }
            }
            if (arc.getEndings() == null || arc.getEndings().isEmpty()) {
                c.warn("arc_endings_missing", arcPath, "endings", "Arc \"" + arcId + "\" has no endings");
            }

            if (arc.getClues() != null) {
                for (int i = 0; i < arc.getClues().size(); i++) {
                    ArcDef.ClueDef cl = arc.getClues().get(i);
                    String cp = "clues[" + i + "]";
                    String cid = trim(cl.getId());
                    if (cid.isEmpty()) {
                        c.error("clue_missing_id", arcPath, cp + ".id", "Arc \"" + arcId + "\" has a clue without id");
                        continue;
                    }
                    checkId(cid, "clue", arcPath, cp + ".id", c);
                    if (!allClueIds.add(cid)) c.error("duplicate_clue", arcPath, cp + ".id", "Duplicate clue ID: " + cid);
                    String nodeId = trim(cl.getNodeId());
                    if (!arcNodeIds.contains(nodeId)) {
                        c.error("clue_unknown_node", arcPath, cp + ".nodeId",
                                "Clue \"" + cid + "\" references unknown node: " + nodeId);
                    }
                    String content = nz(cl.getContent());
                    if (content.isBlank()) {
                        c.error("clue_missing_content", arcPath, cp + ".content", "Clue \"" + cid + "\" is missing content");
                    } else if (content.length() > CLUE_TEXT_MAX) {
                        c.error("clue_content_too_long", arcPath, cp + ".content",
                                "Clue \"" + cid + "\" content exceeds " + CLUE_TEXT_MAX + " characters");
                    }
                }
            }

            if (arc.getThreats() != null) {
                for (int i = 0; i < arc.getThreats().size(); i++) {
                    ArcDef.ThreatDef t = arc.getThreats().get(i);
                    String tp = "threats[" + i + "]";
                    String tn = trim(t.getName());
                    if (tn.isEmpty()) {
                        c.error("threat_missing_name", arcPath, tp + ".name", "Arc \"" + arcId + "\" has a threat without name");
                        continue;
                    }
                    if (t.getSteps() == null || t.getSteps().isEmpty()) {
                        c.error("threat_missing_steps", arcPath, tp + ".steps", "Threat \"" + tn + "\" is missing steps");
                    }
                    if (t.getHoursPerStep() <= 0) {
                        c.error("threat_invalid_hours", arcPath, tp + ".hoursPerStep",
                                "Threat \"" + tn + "\" hoursPerStep must be greater than 0");
                    }
                    if (t.getPlaces() != null && !t.getPlaces().isEmpty()
                            && t.getSteps() != null && t.getPlaces().size() != t.getSteps().size()) {
                        c.error("threat_places_mismatch", arcPath, tp + ".places",
                                "Threat \"" + tn + "\" places must be empty or have the same length as steps");
                    }
                    String fail = trim(t.getFailOutcome());
                    if (!fail.isEmpty() && !endingIds.contains(fail)) {
                        c.error("threat_unknown_outcome", arcPath, tp + ".failOutcome",
                                "Threat \"" + tn + "\" failOutcome references unknown ending: " + fail);
                    }
                }
            }
            if (arc.getThreats() == null || arc.getThreats().isEmpty()) {
                c.warn("arc_threats_missing", arcPath, "threats", "Arc \"" + arcId + "\" has no threats/time pressure");
            }
        }
        if (!startArc.isBlank() && !arcIds.contains(startArc)) {
            c.error("start_arc_missing", "scenario.json", "startArc", "Start arc not found in arcs: " + startArc);
        }
        return allNodeIds;
    }
}
