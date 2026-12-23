package com.wanxiang.engine.service.scenario;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanxiang.engine.scenario.CharacterDef;
import com.wanxiang.engine.scenario.ScenarioFileLimits;
import com.wanxiang.engine.scenario.ScenarioPackage;
import com.wanxiang.engine.service.scenario.ScenarioValidationSupport.CharacterInfo;
import com.wanxiang.engine.service.scenario.ScenarioValidationSupport.Collector;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.wanxiang.engine.service.scenario.ScenarioValidationSupport.*;

/** 剧本结构化校验：结构化角色卡/旧版角色卡、秘密、物品、信念与关系种子文件。 */
final class ScenarioCharacterValidator {

    private ScenarioCharacterValidator() {}

    static CharacterInfo validateCharacters(ScenarioPackage pkg, ObjectMapper om, Collector c,
                                                    Map<String, String> templateRefs, Set<String> itemDocKeys,
                                                    Set<String> regionIds) {
        CharacterInfo info = new CharacterInfo();
        Set<String> secretIds = new LinkedHashSet<>();
        for (ScenarioPackage.CharacterEntry entry : pkg.getCharacters()) {
            String dirName = entry.getDir().getFileName().toString();
            if (entry.isStructured()) {
                CharacterDef.PublicFile pub = entry.getPublicFile();
                CharacterDef.SecretFile sec = entry.getSecretFile();
                String pubPath = "characters/" + dirName + "/public.json";
                String secPath = "characters/" + dirName + "/secret.json";
                String id = trim(pub.getId());
                String secId = trim(sec.getId());
                if (id.isEmpty()) {
                    c.error("character_missing_id", pubPath, "id",
                            "Character directory " + dirName + " public.json is missing id");
                    continue;
                }
                checkId(id, "character", pubPath, "id", c);
                if (!id.equals(secId)) {
                    c.error("character_id_mismatch", secPath, "id",
                            "Character \"" + id + "\" has mismatched ids in public.json and secret.json");
                }
                if (!info.ids.add(id)) c.error("duplicate_character", pubPath, "id", "Duplicate character ID: " + id);
                String name = trim(pub.getName());
                if (name.isEmpty()) c.error("character_missing_name", pubPath, "name", "Character \"" + id + "\" is missing name");
                else if (name.length() > NAME_MAX) {
                    c.error("character_name_too_long", pubPath, "name",
                            "Character \"" + id + "\" name exceeds " + NAME_MAX + " characters");
                }
                checkEnum(pub.getKind(), List.of("INDIVIDUAL", "FACTION", "REGION"), "角色「" + id + "」kind",
                        pubPath, "kind", c);
                String control = trim(pub.getControl());
                if (control.isEmpty()) {
                    c.error("character_missing_control", pubPath, "control",
                            "Character \"" + id + "\" is missing control (PLAYER/AI)");
                } else if (!List.of("PLAYER", "AI").contains(control)) {
                    c.error("character_invalid_control", pubPath, "control",
                            "Character \"" + id + "\" has invalid control: " + control);
                } else info.controls.put(id, control);
                if (pub.getData() != null && pub.getData().getRegionId() != null
                        && !pub.getData().getRegionId().isBlank() && !regionIds.contains(pub.getData().getRegionId().trim())) {
                    c.error("unknown_character_region", pubPath, "data.regionId",
                            "Character \"" + id + "\" public regionId references unknown region: " + pub.getData().getRegionId().trim());
                }
                if (sec.getData() != null && sec.getData().getRegionId() != null
                        && !sec.getData().getRegionId().isBlank() && !regionIds.contains(sec.getData().getRegionId().trim())) {
                    c.error("unknown_character_region", secPath, "data.regionId",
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
                            c.error("secret_missing_id", secPath, "data.secrets[" + i + "].id",
                                    "Character \"" + id + "\" has a secret without id");
                            continue;
                        }
                        if (!secretIds.add(sid)) {
                            c.error("duplicate_secret", secPath, "data.secrets[" + i + "].id", "Duplicate secret ID: " + sid);
                        }
                        if (trim(s.getText()).isEmpty()) {
                            c.error("secret_missing_text", secPath, "data.secrets[" + i + "].text",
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
                                c.error("character_item_missing_name", secPath, ip + ".name",
                                        "Character \"" + id + "\" has an item without name");
                            }
                            String worldItem = trim(item.getWorldItem());
                            if (!worldItem.isEmpty() && !itemDocKeys.contains(worldItem)) {
                                c.error("unknown_world_item", secPath, ip + ".worldItem",
                                        "Character \"" + id + "\" item references unknown worldItem: " + worldItem);
                            }
                        }
                    }
                    CharacterDef.AgendaDef agenda = sec.getData().getAgenda();
                    if (agenda != null && agenda.getHoursPerStep() != null && agenda.getHoursPerStep() <= 0) {
                        c.error("invalid_agenda_hours", secPath, "data.agenda.hoursPerStep",
                                "Character \"" + id + "\" agenda.hoursPerStep must be greater than 0");
                    }
                    if (sec.getData().getSecrets() == null || sec.getData().getSecrets().isEmpty()) {
                        c.warn("character_secrets_missing", secPath, "data.secrets",
                                "Character \"" + id + "\" has no secrets");
                    }
                    boolean noAgenda = agenda == null || agenda.getSteps() == null || agenda.getSteps().isEmpty();
                    if (noAgenda) {
                        String hint = "AI".equals(control)
                                ? "off-screen actions may stay static"
                                : "if replaced by a custom protagonist it will act as AI without off-screen actions";
                        c.warn("character_agenda_missing", secPath, "data.agenda",
                                "Character \"" + id + "\" has no agenda; " + hint);
                    }
                    if (trim(sec.getData().getPersona()).isEmpty()) {
                        c.warn("character_persona_missing", secPath, "data.persona",
                                "Character \"" + id + "\" has no persona; role-play replies may be flat");
                    }
                    if (trim(sec.getData().getExamples()).isEmpty()) {
                        c.warn("character_examples_missing", secPath, "data.examples",
                                "Character \"" + id + "\" has no examples; role-play voice may drift");
                    }
                    if (sec.getBeliefs() == null || sec.getBeliefs().isEmpty()) {
                        c.warn("character_beliefs_missing", secPath, "beliefs",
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
                            c.error("invalid_belief_layer", secPath, bp + ".layer",
                                    "Character \"" + id + "\" has invalid beliefs.layer: " + layer);
                        }
                        String tv = trim(b.getTruthValue());
                        if (!List.of("TRUE", "FALSE", "UNKNOWN").contains(tv)) {
                            c.error("invalid_belief_truth", secPath, bp + ".truthValue",
                                    "Character \"" + id + "\" has invalid beliefs.truthValue: " + tv);
                        }
                        if (b.getCertainty() < 0 || b.getCertainty() > 1) {
                            c.error("invalid_belief_certainty", secPath, bp + ".certainty",
                                    "Character \"" + id + "\" beliefs.certainty must be between 0 and 1");
                        }
                    }
                }
                Path relFile = entry.getDir().resolve("relations.jsonl");
                String relPath = "characters/" + dirName + "/relations.jsonl";
                if (Files.isRegularFile(relFile)) {
                    int lineNo = 0;
                    try {
                        ScenarioFileLimits.checkText(relFile, relPath);
                        for (String line : Files.readAllLines(relFile, StandardCharsets.UTF_8)) {
                            lineNo++;
                            if (line.isBlank()) continue;
                            try {
                                CharacterDef.RelationLine r = om.readValue(line, CharacterDef.RelationLine.class);
                                for (String k : r.getExtra().keySet()) {
                                    c.error("unknown_relation_field", relPath, "line " + lineNo,
                                            "Character \"" + id + "\" relations.jsonl line " + lineNo + " has unknown field: " + k);
                                }
                                if (r.getSubject() != null && !r.getSubject().isBlank()) {
                                    info.relationSubjects.put(id + ":" + lineNo, r.getSubject().trim());
                                }
                            } catch (Exception e) {
                                c.error("invalid_relation_json", relPath, "line " + lineNo,
                                        "Character \"" + id + "\" relations.jsonl line " + lineNo + " is not valid JSON");
                            }
                        }
                    } catch (Exception e) {
                        c.error("read_failed", relPath, "",
                                "Failed to read character \"" + id + "\" relations.jsonl: " + e.getMessage());
                    }
                }
            } else {
                CharacterDef.LegacyCard card = entry.getLegacyCard();
                String cardPath = "characters/" + dirName + "/card.json";
                String id = trim(card.getId());
                if (id.isEmpty()) {
                    c.error("character_missing_id", cardPath, "id",
                            "Character directory " + dirName + " card.json is missing id");
                    continue;
                }
                checkId(id, "character", cardPath, "id", c);
                if (!info.ids.add(id)) c.error("duplicate_character", cardPath, "id", "Duplicate character ID: " + id);
                String name = trim(card.getName());
                if (name.isEmpty()) c.error("character_missing_name", cardPath, "name", "Character \"" + id + "\" is missing name");
                else if (name.length() > NAME_MAX) {
                    c.error("character_name_too_long", cardPath, "name",
                            "Character \"" + id + "\" name exceeds " + NAME_MAX + " characters");
                }
                String control = trim(card.getControl());
                if (control.isEmpty()) {
                    c.error("character_missing_control", cardPath, "control",
                            "Character \"" + id + "\" is missing control (PLAYER/AI)");
                } else if (!List.of("PLAYER", "AI").contains(control)) {
                    c.error("character_invalid_control", cardPath, "control",
                            "Character \"" + id + "\" has invalid control: " + control);
                } else info.controls.put(id, control);
            }
        }
        return info;
    }
}
