package com.wanxiang.engine.service.scenario;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanxiang.engine.scenario.ArcDef;
import com.wanxiang.engine.scenario.ValidationCode;
import com.wanxiang.engine.scenario.CharacterDef;
import com.wanxiang.engine.scenario.Extensible;
import com.wanxiang.engine.scenario.ScenarioManifest;
import com.wanxiang.engine.scenario.ScenarioPackage;
import com.wanxiang.engine.scenario.TemplateDef;
import com.wanxiang.engine.scenario.ValidationIssue;
import com.wanxiang.engine.scenario.ValidationResult;
import com.wanxiang.engine.scenario.WorldDef;
import com.wanxiang.engine.service.store.FileStore;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.wanxiang.engine.service.scenario.ScenarioValidationSupport.CharacterInfo;
import com.wanxiang.engine.service.scenario.ScenarioValidationSupport.Collector;

import static com.wanxiang.engine.service.scenario.ScenarioWorldValidator.*;
import static com.wanxiang.engine.service.scenario.ScenarioCharacterValidator.*;
import static com.wanxiang.engine.service.scenario.ScenarioArcValidator.*;
import static com.wanxiang.engine.service.scenario.ScenarioValidationSupport.*;

/**
 * 剧本静态完整性校验（导入 / 发布 / 编辑器共用），基于 ScenarioPackage 的类型化 JavaBean 模型。
 * 结构化结果区分 error / warning，并带 path / field 定位。
 */
public final class ScenarioValidator {

    private ScenarioValidator() {}

    /** 兼容旧调用：只返回阻断性错误文本列表 */
    public static List<String> validate(FileStore fileStore, Path root, ObjectMapper om) {
        return validateDetailed(fileStore, root, om).errorMessages();
    }

    /** 结构化校验：errors 阻断试玩/发布，warnings 只提示 */
    public static ValidationResult validateDetailed(FileStore fileStore, Path root, ObjectMapper om) {
        Collector c = new Collector();
        if (root == null || !fileStore.isDirectory(root)) {
            c.issue(ValidationCode.MISSING_ROOT, "", "", "Scenario directory does not exist");
            return c.result();
        }
        if (!fileStore.isRegularFile(root.resolve("scenario.json"))) {
            c.issue(ValidationCode.MISSING_MANIFEST, "scenario.json", "", "Missing scenario.json");
            return c.result();
        }
        ScenarioPackage pkg;
        try {
            pkg = ScenarioPackage.read(fileStore, root, om);
        } catch (IllegalArgumentException e) {
            c.issue(ValidationCode.PARSE_ERROR, "scenario.json", "", e.getMessage());
            return c.result();
        }
        validateUnknownFields(pkg, c);
        ScenarioManifest manifest = pkg.getManifest();
        WorldDef world = pkg.getWorld();
        String playerId = trim(manifest.getPlayerId());
        String startArc = trim(manifest.getStartArc());
        String entryLocation = manifest.getEntry() == null ? "" : trim(manifest.getEntry().getLocation());
        int schemaVersion = manifest.getSchemaVersion() == null ? 1 : manifest.getSchemaVersion();
        if (schemaVersion != 1) {
            c.issue(ValidationCode.UNSUPPORTED_SCHEMA_VERSION, "scenario.json", "schemaVersion",
                    "scenario.json schemaVersion is not supported: " + schemaVersion);
        }
        String language = trim(manifest.getLanguage());
        if (!language.isEmpty() && !List.of("zh-CN", "en").contains(language)) {
            c.issue(ValidationCode.INVALID_LANGUAGE, "scenario.json", "language",
                    "scenario.json language is invalid (expected zh-CN or en): " + language);
        }
        if (trim(manifest.getName()).isEmpty()) {
            c.issue(ValidationCode.MISSING_NAME, "scenario.json", "name", "scenario.json is missing name");
        }
        if (playerId.isEmpty()) {
            c.issue(ValidationCode.MISSING_PLAYER_ID, "scenario.json", "playerId", "scenario.json is missing playerId");
        }
        if (startArc.isEmpty()) {
            c.issue(ValidationCode.MISSING_START_ARC, "scenario.json", "startArc", "scenario.json is missing startArc");
        }
        if (entryLocation.isEmpty()) {
            c.issue(ValidationCode.MISSING_ENTRY_LOCATION, "scenario.json", "entry.location",
                    "scenario.json is missing entry.location");
        }

        Set<String> regionIds = validateWorldActors(world.getRegions(), "region", c);
        Set<String> factionIds = validateWorldActors(world.getFactions(), "faction", c);
        if (!entryLocation.isEmpty() && !regionIds.contains(entryLocation)) {
            c.issue(ValidationCode.UNKNOWN_ENTRY_LOCATION, "scenario.json", "entry.location",
                    "scenario.json entry.location does not exist in world/regions/*.json: " + entryLocation);
        }
        Set<String> factIds = new LinkedHashSet<>();
        if (world.getFacts() != null) {
            for (int i = 0; i < world.getFacts().size(); i++) {
                WorldDef.FactDef f = world.getFacts().get(i);
                String p = "world/world.json";
                String fp = "facts[" + i + "]";
                String id = trim(f.getId());
                if (id.isEmpty()) {
                    c.issue(ValidationCode.WORLD_FACT_MISSING_ID, p, fp + ".id", "world.facts contains an entry without id");
                    continue;
                }
                checkId(id, "world fact", p, fp + ".id", c);
                if (!factIds.add(id)) c.issue(ValidationCode.DUPLICATE_WORLD_FACT, p, fp + ".id", "Duplicate world fact ID: " + id);
                String text = nz(f.getText());
                if (text.isBlank()) c.issue(ValidationCode.WORLD_FACT_MISSING_TEXT, p, fp + ".text", "World fact \"" + id + "\" is missing text");
                else if (text.length() > FACT_TEXT_MAX) {
                    c.issue(ValidationCode.WORLD_FACT_TEXT_TOO_LONG, p, fp + ".text",
                            "World fact \"" + id + "\" text exceeds " + FACT_TEXT_MAX + " characters");
                }
                boolean hasLockedKeywords = f.getKeywords() != null && f.getKeywords().stream().anyMatch(k -> k != null && !k.isBlank());
                if (!trim(f.getLockedUntil()).isEmpty() && !hasLockedKeywords) {
                    c.issue(ValidationCode.WORLD_FACT_LOCKED_WITHOUT_KEYWORDS, p, fp + ".keywords",
                            "World fact \"" + id + "\" is lockedUntil " + trim(f.getLockedUntil()) + " but has no keywords; narrative hard guard cannot match it");
                }
            }
        }
        List<String[]> memberships = new ArrayList<>();
        if (world.getMemberships() != null) {
            for (int i = 0; i < world.getMemberships().size(); i++) {
                WorldDef.MembershipDef m = world.getMemberships().get(i);
                memberships.add(new String[]{trim(m.getActorId()), trim(m.getOrgId())});
            }
        }
        if (world.getOrgKnowledge() != null) {
            for (int i = 0; i < world.getOrgKnowledge().size(); i++) {
                WorldDef.OrgKnowledgeDef k = world.getOrgKnowledge().get(i);
                String orgId = trim(k.getOrgId());
                String factId = trim(k.getFactId());
                String fp = "orgKnowledge[" + i + "]";
                if (orgId.isEmpty() || !factionIds.contains(orgId)) {
                    c.issue(ValidationCode.UNKNOWN_ORG_REFERENCE, "world/world.json", fp + ".orgId",
                            "orgKnowledge references missing or unknown faction: " + orgId);
                }
                if (factId.isEmpty() || !factIds.contains(factId)) {
                    c.issue(ValidationCode.UNKNOWN_FACT_REFERENCE, "world/world.json", fp + ".factId",
                            "orgKnowledge references missing or unknown world fact: " + factId);
                }
            }
        }
        validateDocs(fileStore, root, world.getDocs(), regionIds, factionIds, c);
        Set<String> itemDocKeys = world.getDocs() != null && world.getDocs().getItems() != null
                ? world.getDocs().getItems().keySet() : Set.of();
        if (world.getDocs() == null || trim(world.getDocs().getWorld()).isEmpty()) {
            c.issue(ValidationCode.WORLD_DOC_MISSING, "world/world.json", "docs.world",
                    "World overview doc is not configured (world.docs.world); narrative context may be thin");
        }
        if (world.getFacts() == null || world.getFacts().isEmpty()) {
            c.issue(ValidationCode.WORLD_FACTS_EMPTY, "world/world.json", "facts",
                    "world.facts is empty; long-term world truths may be hard to keep consistent");
        }

        Map<String, String> templateRefs = new LinkedHashMap<>();
        Set<String> templateIds = validateTemplates(pkg, c);
        CharacterInfo chars = validateCharacters(fileStore, pkg, om, c, templateRefs, itemDocKeys, regionIds);
        if (manifest.getParty() != null) {
            for (int i = 0; i < manifest.getParty().size(); i++) {
                String pid = manifest.getParty().get(i);
                if (pid != null && !pid.isBlank() && !chars.ids.contains(pid.trim())) {
                    c.issue(ValidationCode.UNKNOWN_PARTY_MEMBER, "scenario.json", "party[" + i + "]",
                            "party references unknown character: " + pid);
                }
            }
        }
        if (!playerId.isEmpty()) {
            if (!chars.ids.contains(playerId)) {
                c.issue(ValidationCode.MISSING_PLAYER_CARD, "scenario.json", "playerId",
                        "Protagonist card not found in characters: " + playerId);
            } else if (chars.controls.containsKey(playerId) && !"PLAYER".equals(chars.controls.get(playerId))) {
                c.issue(ValidationCode.PLAYER_CONTROL_INVALID, "scenario.json", "playerId",
                        "playerId character control must be PLAYER: " + playerId);
            }
        }
        for (Map.Entry<String, String> e : templateRefs.entrySet()) {
            if (!templateIds.contains(e.getValue())) {
                c.issue(ValidationCode.UNKNOWN_TEMPLATE_REFERENCE, "", "templates",
                        "Character \"" + e.getKey() + "\" templates reference unknown template: " + e.getValue());
            }
        }
        for (Map.Entry<String, Set<String>> e : chars.knownBy.entrySet()) {
            for (String k : e.getValue()) {
                if (!chars.ids.contains(k)) {
                    c.issue(ValidationCode.UNKNOWN_SECRET_KNOWN_BY, "", "secret.knownBy",
                            "Secret \"" + e.getKey() + "\" knownBy references unknown character: " + k);
                }
            }
        }
        for (Map.Entry<String, String> e : chars.relationSubjects.entrySet()) {
            if (!chars.ids.contains(e.getValue())) {
                c.issue(ValidationCode.UNKNOWN_RELATION_TARGET, "", "relations.jsonl",
                        "Character \"" + e.getKey().split(":")[0] + "\" relations reference unknown character: " + e.getValue());
            }
        }
        for (String[] m : memberships) {
            if (m[0].isEmpty() || !chars.ids.contains(m[0])) {
                c.issue(ValidationCode.UNKNOWN_MEMBER, "world/world.json", "memberships",
                        "memberships references missing or unknown character: " + m[0]);
            }
            if (m[1].isEmpty() || !factionIds.contains(m[1])) {
                c.issue(ValidationCode.UNKNOWN_MEMBERSHIP_FACTION, "world/world.json", "memberships",
                        "memberships references missing or unknown faction: " + m[1]);
            }
        }

        Set<String> nodeIds = validateArcs(pkg, startArc, c);
        if (world.getFacts() != null) {
            for (int i = 0; i < world.getFacts().size(); i++) {
                WorldDef.FactDef f = world.getFacts().get(i);
                String locked = trim(f.getLockedUntil());
                if (!locked.isEmpty() && !nodeIds.contains(locked)) {
                    c.issue(ValidationCode.UNKNOWN_LOCKED_UNTIL, "world/world.json", "facts[" + i + "].lockedUntil",
                            "World fact \"" + trim(f.getId()) + "\" lockedUntil references unknown node: " + locked);
                }
            }
        }
        if (world.getAnchors() != null) {
            Set<String> anchorIds = new LinkedHashSet<>();
            for (int i = 0; i < world.getAnchors().size(); i++) {
                WorldDef.AnchorDef a = world.getAnchors().get(i);
                String ap = "anchors[" + i + "]";
                String aid = trim(a.getId());
                if (aid.isEmpty()) {
                    c.issue(ValidationCode.ANCHOR_MISSING_ID, "world/world.json", ap + ".id", "Time anchor is missing id");
                } else {
                    checkId(aid, "anchor", "world/world.json", ap + ".id", c);
                    if (!anchorIds.add(aid)) {
                        c.issue(ValidationCode.DUPLICATE_ANCHOR, "world/world.json", ap + ".id", "Duplicate time anchor ID: " + aid);
                    }
                }
                if (a.getDay() < 1) {
                    c.issue(ValidationCode.ANCHOR_INVALID_DAY, "world/world.json", ap + ".day", "Anchor \"" + aid + "\" day must be >= 1");
                }
                if (a.getHour() < 0 || a.getHour() > 23) {
                    c.issue(ValidationCode.ANCHOR_INVALID_HOUR, "world/world.json", ap + ".hour", "Anchor \"" + aid + "\" hour must be 0..23");
                }
                if (a.getMinute() < 0 || a.getMinute() > 59) {
                    c.issue(ValidationCode.ANCHOR_INVALID_MINUTE, "world/world.json", ap + ".minute", "Anchor \"" + aid + "\" minute must be 0..59");
                }
                String ev = trim(a.getEvent());
                if (ev.isEmpty()) {
                    c.issue(ValidationCode.ANCHOR_MISSING_EVENT, "world/world.json", ap + ".event", "Anchor \"" + aid + "\" is missing event");
                } else if (ev.length() > 200) {
                    c.issue(ValidationCode.ANCHOR_EVENT_TOO_LONG, "world/world.json", ap + ".event", "Anchor \"" + aid + "\" event exceeds 200 characters");
                }
            }
        }

        if (manifest.getPromptExtras() != null) {
            manifest.getPromptExtras().toMap().forEach((k, rel) ->
                    checkRelativeFile(fileStore, root, rel, "promptExtras." + k, "scenario.json", "promptExtras." + k, c));
        }
        return c.result();
    }
}
