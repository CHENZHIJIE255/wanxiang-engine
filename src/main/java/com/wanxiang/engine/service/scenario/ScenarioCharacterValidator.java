package com.wanxiang.engine.service.scenario;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanxiang.engine.scenario.CharacterDef;
import com.wanxiang.engine.scenario.ValidationCode;
import com.wanxiang.engine.scenario.ScenarioFileLimits;
import com.wanxiang.engine.scenario.ScenarioPackage;
import com.wanxiang.engine.service.scenario.ScenarioValidationSupport.CharacterInfo;
import com.wanxiang.engine.service.scenario.ScenarioValidationSupport.Collector;
import com.wanxiang.engine.service.store.FileStore;

import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.wanxiang.engine.service.scenario.ScenarioValidationSupport.*;

/** 剧本结构化校验：角色公开/秘密卡、物品、信念与关系种子文件。 */
final class ScenarioCharacterValidator {

    private ScenarioCharacterValidator() {}

    static CharacterInfo validateCharacters(FileStore fileStore, ScenarioPackage pkg, ObjectMapper om, Collector c,
                                            Map<String, String> templateRefs, Set<String> itemDocKeys,
                                            Set<String> regionIds) {
        CharacterInfo info = new CharacterInfo();
        Set<String> secretIds = new LinkedHashSet<>();
        for (ScenarioPackage.CharacterEntry entry : pkg.getCharacters()) {
            String dirName = entry.getDir().getFileName().toString();
            CharacterDef.PublicFile pub = entry.getPublicFile();
            CharacterDef.SecretFile sec = entry.getSecretFile();
            String pubPath = "characters/" + dirName + "/public.json";
            String secPath = "characters/" + dirName + "/secret.json";
            String id = trim(pub.getId());
            String secId = trim(sec.getId());
            if (id.isEmpty()) {
                c.issue(ValidationCode.CHARACTER_MISSING_ID, pubPath, "id",
                        "Character directory " + dirName + " public.json is missing id");
                continue;
            }
            checkId(id, "character", pubPath, "id", c);
            if (!id.equals(secId)) {
                c.issue(ValidationCode.CHARACTER_ID_MISMATCH, secPath, "id",
                        "Character \"" + id + "\" has mismatched ids in public.json and secret.json");
            }
            if (!info.ids.add(id)) c.issue(ValidationCode.DUPLICATE_CHARACTER, pubPath, "id", "Duplicate character ID: " + id);
            String name = trim(pub.getName());
            if (name.isEmpty()) c.issue(ValidationCode.CHARACTER_MISSING_NAME, pubPath, "name", "Character \"" + id + "\" is missing name");
            else if (name.length() > NAME_MAX) {
                c.issue(ValidationCode.CHARACTER_NAME_TOO_LONG, pubPath, "name",
                        "Character \"" + id + "\" name exceeds " + NAME_MAX + " characters");
            }
            checkEnum(pub.getKind(), List.of("INDIVIDUAL", "FACTION", "REGION"), "角色「" + id + "」kind",
                    pubPath, "kind", c);
            String control = trim(pub.getControl());
            if (control.isEmpty()) {
                c.issue(ValidationCode.CHARACTER_MISSING_CONTROL, pubPath, "control",
                        "Character \"" + id + "\" is missing control (PLAYER/AI)");
            } else if (!List.of("PLAYER", "AI").contains(control)) {
                c.issue(ValidationCode.CHARACTER_INVALID_CONTROL, pubPath, "control",
                        "Character \"" + id + "\" has invalid control: " + control);
            } else info.controls.put(id, control);
            if (pub.getData() != null && pub.getData().getRegionId() != null
                    && !pub.getData().getRegionId().isBlank() && !regionIds.contains(pub.getData().getRegionId().trim())) {
                c.issue(ValidationCode.UNKNOWN_CHARACTER_REGION, pubPath, "data.regionId",
                        "Character \"" + id + "\" public regionId references unknown region: " + pub.getData().getRegionId().trim());
            }
            if (sec.getData() != null && sec.getData().getRegionId() != null
                    && !sec.getData().getRegionId().isBlank() && !regionIds.contains(sec.getData().getRegionId().trim())) {
                c.issue(ValidationCode.UNKNOWN_CHARACTER_REGION, secPath, "data.regionId",
                        "Character \"" + id + "\" secret regionId references unknown region: " + sec.getData().getRegionId().trim());
            }
            if (pub.getTemplates() != null) {
                for (String tid : pub.getTemplates()) {
                    if (tid != null && !tid.isBlank()) templateRefs.put(id, tid.trim());
                }
            }
            if (sec.getData() != null && sec.getData().getSecrets() != null) {
                for (int i = 0; i < sec.getData().getSecrets().size(); i++) {
                    CharacterDef.SecretDef s = sec.getData().getSecrets().get(i);
                    String sid = trim(s.getId());
                    if (sid.isEmpty()) {
                        c.issue(ValidationCode.SECRET_MISSING_ID, secPath, "data.secrets[" + i + "].id",
                                "Character \"" + id + "\" has a secret without id");
                        continue;
                    }
                    if (!secretIds.add(sid)) {
                        c.issue(ValidationCode.DUPLICATE_SECRET, secPath, "data.secrets[" + i + "].id", "Duplicate secret ID: " + sid);
                    }
                    if (trim(s.getText()).isEmpty()) {
                        c.issue(ValidationCode.SECRET_MISSING_TEXT, secPath, "data.secrets[" + i + "].text",
                                "Secret \"" + sid + "\" is missing text");
                    }
                    Set<String> kb = new LinkedHashSet<>();
                    if (s.getKnownBy() != null) for (String k : s.getKnownBy()) if (k != null && !k.isBlank()) kb.add(k.trim());
                    info.knownBy.put(sid, kb);
                }
            }
            if (sec.getData() != null) {
                if (sec.getData().getItems() != null) {
                    for (int i = 0; i < sec.getData().getItems().size(); i++) {
                        CharacterDef.ItemDef item = sec.getData().getItems().get(i);
                        if (item == null) continue;
                        String ip = "data.items[" + i + "]";
                        if (trim(item.getName()).isEmpty()) {
                            c.issue(ValidationCode.CHARACTER_ITEM_MISSING_NAME, secPath, ip + ".name",
                                    "Character \"" + id + "\" has an item without name");
                        }
                        String worldItem = trim(item.getWorldItem());
                        if (!worldItem.isEmpty() && !itemDocKeys.contains(worldItem)) {
                            c.issue(ValidationCode.UNKNOWN_WORLD_ITEM, secPath, ip + ".worldItem",
                                    "Character \"" + id + "\" item references unknown worldItem: " + worldItem);
                        }
                    }
                }
                CharacterDef.AgendaDef agenda = sec.getData().getAgenda();
                if (agenda != null && agenda.getHoursPerStep() != null && agenda.getHoursPerStep() <= 0) {
                    c.issue(ValidationCode.INVALID_AGENDA_HOURS, secPath, "data.agenda.hoursPerStep",
                            "Character \"" + id + "\" agenda.hoursPerStep must be greater than 0");
                }
                if (sec.getData().getSecrets() == null || sec.getData().getSecrets().isEmpty()) {
                    c.issue(ValidationCode.CHARACTER_SECRETS_MISSING, secPath, "data.secrets",
                            "Character \"" + id + "\" has no secrets");
                }
                boolean noAgenda = agenda == null || agenda.getSteps() == null || agenda.getSteps().isEmpty();
                if (noAgenda) {
                    String hint = "AI".equals(control)
                            ? "off-screen actions may stay static"
                            : "if replaced by a custom protagonist it will act as AI without off-screen actions";
                    c.issue(ValidationCode.CHARACTER_AGENDA_MISSING, secPath, "data.agenda",
                            "Character \"" + id + "\" has no agenda; " + hint);
                }
                if (trim(sec.getData().getPersona()).isEmpty()) {
                    c.issue(ValidationCode.CHARACTER_PERSONA_MISSING, secPath, "data.persona",
                            "Character \"" + id + "\" has no persona; role-play replies may be flat");
                }
                if (trim(sec.getData().getExamples()).isEmpty()) {
                    c.issue(ValidationCode.CHARACTER_EXAMPLES_MISSING, secPath, "data.examples",
                            "Character \"" + id + "\" has no examples; role-play voice may drift");
                }
                if (sec.getBeliefs() == null || sec.getBeliefs().isEmpty()) {
                    c.issue(ValidationCode.CHARACTER_BELIEFS_MISSING, secPath, "beliefs",
                            "Character \"" + id + "\" has no beliefs; knowledge boundaries may stay flat");
                }
            }
            if (sec.getBeliefs() != null) {
                for (int i = 0; i < sec.getBeliefs().size(); i++) {
                    CharacterDef.BeliefDef b = sec.getBeliefs().get(i);
                    if (b == null) continue;
                    String bp = "beliefs[" + i + "]";
                    String layer = trim(b.getLayer());
                    if (!List.of("CORE_WORLDVIEW", "CURRENT", "COMMON").contains(layer)) {
                        c.issue(ValidationCode.INVALID_BELIEF_LAYER, secPath, bp + ".layer",
                                "Character \"" + id + "\" has invalid beliefs.layer: " + layer);
                    }
                    String tv = trim(b.getTruthValue());
                    if (!List.of("TRUE", "FALSE", "UNKNOWN").contains(tv)) {
                        c.issue(ValidationCode.INVALID_BELIEF_TRUTH, secPath, bp + ".truthValue",
                                "Character \"" + id + "\" has invalid beliefs.truthValue: " + tv);
                    }
                    if (b.getCertainty() < 0 || b.getCertainty() > 1) {
                        c.issue(ValidationCode.INVALID_BELIEF_CERTAINTY, secPath, bp + ".certainty",
                                "Character \"" + id + "\" beliefs.certainty must be between 0 and 1");
                    }
                }
            }
            Path relFile = entry.getDir().resolve("relations.jsonl");
            String relPath = "characters/" + dirName + "/relations.jsonl";
            if (fileStore.isRegularFile(relFile)) {
                int lineNo = 0;
                try {
                    ScenarioFileLimits.checkText(fileStore, relFile, relPath);
                    for (String line : fileStore.readAllLines(relFile)) {
                        lineNo++;
                        if (line.isBlank()) continue;
                        try {
                            CharacterDef.RelationLine r = om.readValue(line, CharacterDef.RelationLine.class);
                            for (String k : r.getUnknownFields().keySet()) {
                                c.issue(ValidationCode.UNKNOWN_RELATION_FIELD, relPath, "line " + lineNo,
                                        "Character \"" + id + "\" relations.jsonl line " + lineNo + " has unknown field: " + k);
                            }
                            if (r.getSubject() != null && !r.getSubject().isBlank()) {
                                info.relationSubjects.put(id + ":" + lineNo, r.getSubject().trim());
                            }
                        } catch (Exception e) {
                            c.issue(ValidationCode.INVALID_RELATION_JSON, relPath, "line " + lineNo,
                                    "Character \"" + id + "\" relations.jsonl line " + lineNo + " is not valid JSON");
                        }
                    }
                } catch (Exception e) {
                    c.issue(ValidationCode.READ_FAILED, relPath, "",
                            "Failed to read character \"" + id + "\" relations.jsonl: " + e.getMessage());
                }
            }
        }
        return info;
    }
}
