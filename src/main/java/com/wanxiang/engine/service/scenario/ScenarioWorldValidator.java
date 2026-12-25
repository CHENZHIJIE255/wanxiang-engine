package com.wanxiang.engine.service.scenario;

import com.wanxiang.engine.scenario.ArcDef;
import com.wanxiang.engine.scenario.CharacterDef;
import com.wanxiang.engine.scenario.Extensible;
import com.wanxiang.engine.scenario.ScenarioManifest;
import com.wanxiang.engine.scenario.ScenarioPackage;
import com.wanxiang.engine.scenario.TemplateDef;
import com.wanxiang.engine.scenario.WorldDef;
import com.wanxiang.engine.service.scenario.ScenarioValidationSupport.Collector;
import com.wanxiang.engine.service.store.FileStore;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.wanxiang.engine.service.scenario.ScenarioValidationSupport.*;

/** 剧本结构化校验：世界地区/派系、文档/模板与未知字段检查。 */
final class ScenarioWorldValidator {

    private ScenarioWorldValidator() {}

    static Set<String> validateWorldActors(List<?> actors, String label, Collector c) {
        Set<String> ids = new LinkedHashSet<>();
        if (actors == null) return ids;
        String listKey = "region".equals(label) ? "regions" : "factions";
        for (int i = 0; i < actors.size(); i++) {
            Object o = actors.get(i);
            String id, name, currency = "";
            List<String> commonKnowledge;
            if (o instanceof WorldDef.RegionDef r) {
                id = trim(r.getId()); name = trim(r.getName()); commonKnowledge = r.getCommonKnowledge();
                currency = trim(r.getCurrency());
            } else if (o instanceof WorldDef.FactionDef f) {
                id = trim(f.getId()); name = trim(f.getName()); commonKnowledge = f.getCommonKnowledge();
            } else continue;
            String fp = listKey + "[" + i + "]";
            if (id.isEmpty()) {
                c.error(label + "_missing_id", "world/world.json", fp + ".id", label + " contains an entry without id");
                continue;
            }
            checkId(id, label, "world/world.json", fp + ".id", c);
            if (!ids.add(id)) c.error("duplicate_" + label, "world/world.json", fp + ".id", label + " ID is duplicated: " + id);
            if (name.isEmpty()) {
                c.error(label + "_missing_name", "world/world.json", fp + ".name", label + " \"" + id + "\" is missing name");
            } else if (name.length() > NAME_MAX) {
                c.error(label + "_name_too_long", "world/world.json", fp + ".name",
                        label + " \"" + id + "\" name exceeds " + NAME_MAX + " characters");
            }
            if ("region".equals(label) && currency.length() > 30) {
                c.error("region_currency_too_long", "world/world.json", fp + ".currency",
                        "region \"" + id + "\" currency exceeds 30 characters");
            }
            boolean hasCommon = commonKnowledge != null && commonKnowledge.stream().anyMatch(s -> s != null && !s.isBlank());
            if (!hasCommon) {
                c.warn(label + "_common_knowledge_missing", "world/world.json", fp + ".commonKnowledge",
                        label + " \"" + id + "\" has no commonKnowledge (common sense/locally known facts)");
            }
        }
        if ("region".equals(label)) {
            Map<String, String> parents = new LinkedHashMap<>();
            for (int i = 0; i < actors.size(); i++) {
                if (!(actors.get(i) instanceof WorldDef.RegionDef r)) continue;
                String id = trim(r.getId());
                String parent = trim(r.getParentId());
                if (id.isEmpty() || parent.isEmpty()) continue;
                String fp = listKey + "[" + i + "].parentId";
                if (parent.equals(id)) {
                    c.error("region_parent_self", "world/world.json", fp,
                            "region \"" + id + "\" cannot be its own parent");
                } else if (!ids.contains(parent)) {
                    c.error("region_unknown_parent", "world/world.json", fp,
                            "region \"" + id + "\" parentId references unknown region: " + parent);
                } else {
                    parents.put(id, parent);
                }
            }
            Set<String> reportedCycles = new LinkedHashSet<>();
            for (String start : parents.keySet()) {
                Set<String> pathSeen = new LinkedHashSet<>();
                String cur = start;
                while (cur != null && parents.containsKey(cur)) {
                    if (!pathSeen.add(cur)) {
                        if (pathSeen.stream().noneMatch(reportedCycles::contains)) {
                            c.error("region_parent_cycle", "world/world.json", "regions",
                                    "region parentId cycle detected: " + String.join(" -> ", pathSeen));
                            reportedCycles.addAll(pathSeen);
                        }
                        break;
                    }
                    cur = parents.get(cur);
                }
            }
        }
        return ids;
    }

    static void validateDocs(FileStore fileStore, Path root, WorldDef.Docs docs, Set<String> regionIds,
                             Set<String> factionIds, Collector c) {
        if (docs == null) return;
        String p = "world/world.json";
        checkRelativeFile(fileStore, root, docs.getWorld(), "docs.world", p, "docs.world", c);
        checkDocMap(fileStore, root, docs.getRegions(), "docs.regions", c);
        checkDocMap(fileStore, root, docs.getFactions(), "docs.factions", c);
        checkDocMap(fileStore, root, docs.getItems(), "docs.items", c);
        if (docs.getRegions() != null) {
            for (String rid : docs.getRegions().keySet()) {
                if (!regionIds.contains(rid)) {
                    c.error("unknown_doc_region", p, "docs.regions." + rid, "docs.regions references unknown region: " + rid);
                }
            }
        }
        if (docs.getFactions() != null) {
            for (String fid : docs.getFactions().keySet()) {
                if (!factionIds.contains(fid)) {
                    c.error("unknown_doc_faction", p, "docs.factions." + fid, "docs.factions references unknown faction: " + fid);
                }
            }
        }
        if (docs.getItems() != null) {
            for (String key : docs.getItems().keySet()) {
                if (trim(key).isEmpty()) {
                    c.error("empty_doc_item_key", p, "docs.items", "docs.items contains an empty key");
                }
            }
        }
    }

    static Set<String> validateTemplates(ScenarioPackage pkg, Collector c) {
        Set<String> ids = new LinkedHashSet<>();
        for (ScenarioPackage.TemplateEntry entry : pkg.getTemplates()) {
            TemplateDef t = entry.getTemplate();
            String base = "templates/" + entry.getFile().getFileName();
            String id = trim(t.getId());
            if (id.isEmpty()) {
                c.error("template_missing_id", base, "id", "Template is missing id: " + entry.getFile().getFileName());
                continue;
            }
            checkId(id, "template", base, "id", c);
            ids.add(id);
            String name = trim(t.getName());
            if (name.isEmpty()) c.error("template_missing_name", base, "name", "Template \"" + id + "\" is missing name");
            else if (name.length() > NAME_MAX) {
                c.error("template_name_too_long", base, "name",
                        "Template \"" + id + "\" name exceeds " + NAME_MAX + " characters");
            }
        }
        return ids;
    }

    static void validateUnknownFields(ScenarioPackage pkg, Collector c) {
        ScenarioManifest m = pkg.getManifest();
        ext(c, "scenario.json", m);
        ext(c, "scenario.json.entry", m.getEntry());
        WorldDef w = pkg.getWorld();
        ext(c, "world/world.json", w);
        ext(c, "scenario.json.promptExtras", m.getPromptExtras());
        if (w.hasInlineRegions()) {
            c.error("inline_regions_unsupported", "world/world.json", "regions",
                    "Inline world.regions is no longer supported; put each region in world/regions/<id>.json");
        }
        if (w.hasInlineFactions()) {
            c.error("inline_factions_unsupported", "world/world.json", "factions",
                    "Inline world.factions is no longer supported; put each faction in world/factions/<id>.json");
        }
        if (w.getRegions() != null) {
            for (int i = 0; i < w.getRegions().size(); i++) ext(c, "world.regions[" + i + "]", w.getRegions().get(i));
        }
        if (w.getFactions() != null) {
            for (int i = 0; i < w.getFactions().size(); i++) ext(c, "world.factions[" + i + "]", w.getFactions().get(i));
        }
        if (w.getMemberships() != null) {
            for (int i = 0; i < w.getMemberships().size(); i++) ext(c, "world.memberships[" + i + "]", w.getMemberships().get(i));
        }
        if (w.getOrgKnowledge() != null) {
            for (int i = 0; i < w.getOrgKnowledge().size(); i++) ext(c, "world.orgKnowledge[" + i + "]", w.getOrgKnowledge().get(i));
        }
        if (w.getFacts() != null) {
            for (int i = 0; i < w.getFacts().size(); i++) ext(c, "world.facts[" + i + "]", w.getFacts().get(i));
        }
        if (w.getAnchors() != null) {
            for (int i = 0; i < w.getAnchors().size(); i++) {
                WorldDef.AnchorDef anchor = w.getAnchors().get(i);
                String base = "world.anchors[" + i + "]";
                ext(c, base, anchor);
                if (anchor != null) {
                    ext(c, base + ".effects", anchor.getEffects());
                    if (anchor.getEffects() != null) {
                        if (anchor.getEffects().getIntents() != null) {
                            for (int j = 0; j < anchor.getEffects().getIntents().size(); j++) {
                                ext(c, base + ".effects.intents[" + j + "]", anchor.getEffects().getIntents().get(j));
                            }
                        }
                        if (anchor.getEffects().getItems() != null) {
                            for (int j = 0; j < anchor.getEffects().getItems().size(); j++) {
                                ext(c, base + ".effects.items[" + j + "]", anchor.getEffects().getItems().get(j));
                            }
                        }
                    }
                }
            }
        }
        if (w.getReactions() != null) {
            for (int i = 0; i < w.getReactions().size(); i++) {
                WorldDef.ReactionDef reaction = w.getReactions().get(i);
                String base = "world.reactions[" + i + "]";
                ext(c, base, reaction);
                if (reaction != null) {
                    ext(c, base + ".when", reaction.getWhen());
                    ext(c, base + ".effects", reaction.getEffects());
                    if (reaction.getEffects() != null) {
                        if (reaction.getEffects().getIntents() != null) {
                            for (int j = 0; j < reaction.getEffects().getIntents().size(); j++) {
                                ext(c, base + ".effects.intents[" + j + "]", reaction.getEffects().getIntents().get(j));
                            }
                        }
                        if (reaction.getEffects().getItems() != null) {
                            for (int j = 0; j < reaction.getEffects().getItems().size(); j++) {
                                ext(c, base + ".effects.items[" + j + "]", reaction.getEffects().getItems().get(j));
                            }
                        }
                    }
                }
            }
        }
        ext(c, "world.docs", w.getDocs());

        for (ScenarioPackage.CharacterEntry e : pkg.getCharacters()) {
            String dirName = e.getDir().getFileName().toString();
            CharacterDef.PublicFile pub = e.getPublicFile();
            CharacterDef.SecretFile sec = e.getSecretFile();
            String base = "characters/" + dirName + "/public.json";
            ext(c, base, pub);
            ext(c, base + ".data", pub.getData());
            if (pub.getData() != null) ext(c, base + ".data.cover", pub.getData().getCover());
            String secBase = "characters/" + dirName + "/secret.json";
            ext(c, secBase, sec);
            ext(c, secBase + ".data", sec.getData());
            if (sec.getData() != null) {
                if (sec.getData().getSecrets() != null) {
                    for (int i = 0; i < sec.getData().getSecrets().size(); i++) {
                        ext(c, secBase + ".data.secrets[" + i + "]", sec.getData().getSecrets().get(i));
                    }
                }
                if (sec.getData().getItems() != null) {
                    for (int i = 0; i < sec.getData().getItems().size(); i++) {
                        ext(c, secBase + ".data.items[" + i + "]", sec.getData().getItems().get(i));
                    }
                }
                CharacterDef.MotivesDef motives = sec.getData().getMotives();
                if (motives != null) {
                    ext(c, secBase + ".data.motives", motives);
                    ext(c, secBase + ".data.motives.ultimate", motives.getUltimate());
                    ext(c, secBase + ".data.motives.arc", motives.getArc());
                    ext(c, secBase + ".data.motives.current", motives.getCurrent());
                }
                ext(c, secBase + ".data.agenda", sec.getData().getAgenda());
            }
            if (sec.getBeliefs() != null) {
                for (int i = 0; i < sec.getBeliefs().size(); i++) {
                    ext(c, secBase + ".beliefs[" + i + "]", sec.getBeliefs().get(i));
                }
            }
        }
        for (ScenarioPackage.ArcEntry e : pkg.getArcs()) {
            String base = "arcs/" + e.getDir().getFileName() + "/arc.json";
            ArcDef a = e.getArc();
            ext(c, base, a);
            if (a.getNodes() != null) {
                for (int i = 0; i < a.getNodes().size(); i++) {
                    ArcDef.NodeDef n = a.getNodes().get(i);
                    ext(c, base + ".nodes[" + i + "]", n);
                    if (n != null && n.getOptions() != null) {
                        for (int j = 0; j < n.getOptions().size(); j++) ext(c, base + ".nodes[" + i + "].options[" + j + "]", n.getOptions().get(j));
                    }
                }
            }
            if (a.getClues() != null) for (int i = 0; i < a.getClues().size(); i++) ext(c, base + ".clues[" + i + "]", a.getClues().get(i));
            if (a.getEndings() != null) {
                for (int i = 0; i < a.getEndings().size(); i++) {
                    ArcDef.EndingDef ending = a.getEndings().get(i);
                    String endingBase = base + ".endings[" + i + "]";
                    ext(c, endingBase, ending);
                    if (ending != null && ending.getRules() != null) {
                        for (int j = 0; j < ending.getRules().size(); j++) {
                            ext(c, endingBase + ".rules[" + j + "]", ending.getRules().get(j));
                        }
                    }
                }
            }
            if (a.getThreats() != null) for (int i = 0; i < a.getThreats().size(); i++) ext(c, base + ".threats[" + i + "]", a.getThreats().get(i));
        }
        for (ScenarioPackage.TemplateEntry e : pkg.getTemplates()) {
            String base = "templates/" + e.getFile().getFileName();
            ext(c, base, e.getTemplate());
            if (e.getTemplate() != null) {
                ext(c, base + ".data", e.getTemplate().getData());
                if (e.getTemplate().getData() != null && e.getTemplate().getData().getWorldview() != null) {
                    for (int i = 0; i < e.getTemplate().getData().getWorldview().size(); i++) {
                        ext(c, base + ".data.worldview[" + i + "]", e.getTemplate().getData().getWorldview().get(i));
                    }
                }
            }
        }
    }
}
