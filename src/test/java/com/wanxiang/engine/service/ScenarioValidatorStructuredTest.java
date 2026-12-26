package com.wanxiang.engine.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.wanxiang.engine.scenario.ScenarioPackage;
import com.wanxiang.engine.scenario.ValidationIssue;
import com.wanxiang.engine.scenario.ValidationResult;
import com.wanxiang.engine.service.scenario.ScenarioValidator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ScenarioValidatorStructuredTest {

    private final ObjectMapper om = new ObjectMapper();
    private final com.wanxiang.engine.service.store.FileStore fs = new com.wanxiang.engine.service.store.LocalFileStore();

    private void writeMinimalScenario(Path root) throws Exception {
        Files.createDirectories(root.resolve("world"));
        Files.createDirectories(root.resolve("characters/c_hero"));
        Files.createDirectories(root.resolve("arcs/a_main"));
        Files.writeString(root.resolve("scenario.json"), """
                {"schemaVersion":1,"language":"zh-CN","scenarioId":"s_test","name":"Test Scenario",
                 "description":"d","playerId":"c_hero","startArc":"a_main","party":[],
                 "entry":{"day":1,"hour":8,"minute":0,"location":"r_test"}}
                """);
        Files.createDirectories(root.resolve("world/regions"));
        Files.writeString(root.resolve("world/world.json"), """
                {"facts":[],"docs":{"world":"world/overview.md"}}
                """);
        Files.writeString(root.resolve("world/regions/r_test.json"), """
                {"id":"r_test","name":"Test Region"}
                """);
        Files.writeString(root.resolve("world/overview.md"), "# Overview\n");
        Files.writeString(root.resolve("characters/c_hero/public.json"), """
                {"id":"c_hero","name":"Hero","publicName":"Hero","kind":"INDIVIDUAL","control":"PLAYER","templates":[],"data":{"role":"reporter","known":true}}
                """);
        Files.writeString(root.resolve("characters/c_hero/secret.json"), """
                {"id":"c_hero","trueName":"Hero","trueIdentity":"reporter","data":{"persona":"p","secrets":[],"items":[],"stats":{},"abilities":[],"constraints":[]},"beliefs":[]}
                """);
        Files.writeString(root.resolve("characters/c_hero/relations.jsonl"), "");
        Files.writeString(root.resolve("arcs/a_main/arc.json"), """
                {"id":"a_main","kind":"MAIN","title":"Main","status":"ACTIVE",
                 "nodes":[{"id":"n1","ord":1,"scene":"Start","goal":"g","options":[
                   {"kind":"talk","text":"Talk"},{"kind":"investigate","text":"Look"},
                   {"kind":"push","text":"Push"},{"kind":"risk","text":"Risk"}],
                   "advanceAnyFlags":["main_progress"],"advanceOnLocation":[],"advanceAnyKeywords":[]}],
                 "endings":[],"clues":[],"threats":[]}
                """);
    }

    @Test
    void validScenarioReturnsStructuredWarningsWithoutErrors(@TempDir Path dir) throws Exception {
        Path root = dir.resolve("scenario");
        writeMinimalScenario(root);
        ValidationResult result = ScenarioValidator.validateDetailed(fs, root, om);
        assertTrue(result.isValid());
        assertEquals(0, result.getErrorCount());
        assertTrue(result.errorMessages().isEmpty());
        // 缺 endings / threats / facts 给出 warning，而不是阻断错误
        assertTrue(result.getWarnings().stream().anyMatch(i -> "arc_endings_missing".equals(i.code())));
        assertTrue(result.getWarnings().stream().anyMatch(i -> "arc_threats_missing".equals(i.code())));
        assertTrue(result.getWarnings().stream().anyMatch(i -> "world_facts_empty".equals(i.code())));
        assertTrue(result.getWarnings().stream().anyMatch(i -> "region_common_knowledge_missing".equals(i.code())
                && "world/world.json".equals(i.path()) && i.field().contains("commonKnowledge")));
        assertTrue(result.getWarnings().stream().anyMatch(i -> "character_secrets_missing".equals(i.code())));
        ValidationIssue warning = result.getWarnings().get(0);
        assertEquals("warning", warning.severity());
        assertFalse(warning.path().isBlank());
    }

    @Test
    void errorsCarryPathAndFieldAndLanguageSchemaChecks(@TempDir Path dir) throws Exception {
        Path root = dir.resolve("scenario");
        writeMinimalScenario(root);
        ObjectNode manifest = (ObjectNode) om.readTree(root.resolve("scenario.json").toFile());
        manifest.put("language", "fr");
        manifest.put("schemaVersion", 2);
        manifest.put("name", "");
        om.writerWithDefaultPrettyPrinter().writeValue(root.resolve("scenario.json").toFile(), manifest);

        ValidationResult result = ScenarioValidator.validateDetailed(fs, root, om);
        assertFalse(result.isValid());
        ValidationIssue lang = result.getErrors().stream().filter(i -> "invalid_language".equals(i.code())).findFirst().orElseThrow();
        assertEquals("scenario.json", lang.path());
        assertEquals("language", lang.field());
        ValidationIssue schema = result.getErrors().stream().filter(i -> "unsupported_schema_version".equals(i.code())).findFirst().orElseThrow();
        assertEquals("scenario.json", schema.path());
        assertEquals("schemaVersion", schema.field());
        ValidationIssue name = result.getErrors().stream().filter(i -> "missing_name".equals(i.code())).findFirst().orElseThrow();
        assertEquals("name", name.field());
    }

    @Test
    void rejectsOversizedScenarioDocsAndPromptExtras(@TempDir Path dir) throws Exception {
        Path root = dir.resolve("scenario");
        writeMinimalScenario(root);
        ObjectNode manifest = (ObjectNode) om.readTree(root.resolve("scenario.json").toFile());
        manifest.putObject("promptExtras").put("facts", "prompts/oversized.txt");
        om.writerWithDefaultPrettyPrinter().writeValue(root.resolve("scenario.json").toFile(), manifest);
        Files.createDirectories(root.resolve("prompts"));
        String huge = "x".repeat((int) (1024 * 1024 + 1));
        Files.writeString(root.resolve("world/overview.md"), huge);
        Files.writeString(root.resolve("prompts/oversized.txt"), huge);

        ValidationResult result = ScenarioValidator.validateDetailed(fs, root, om);
        assertFalse(result.isValid());
        assertTrue(result.getErrors().stream().anyMatch(i -> "file_too_large".equals(i.code()) && "docs.world".equals(i.field())),
                "超限文档应报 file_too_large: " + result.getErrors());
        assertTrue(result.getErrors().stream().anyMatch(i -> "file_too_large".equals(i.code()) && "promptExtras.facts".equals(i.field())),
                "超限 promptExtras 应报 file_too_large: " + result.getErrors());
    }

    @Test
    void rejectsOversizedScenarioJsonFile(@TempDir Path dir) throws Exception {
        Path root = dir.resolve("scenario");
        writeMinimalScenario(root);
        Files.writeString(root.resolve("characters/c_hero/secret.json"), "{\"id\":\"c_hero\",\"pad\":\"" + "x".repeat(2 * 1024 * 1024 + 1) + "\"}");
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> ScenarioPackage.read(fs, root, om));
        assertTrue(e.getMessage().contains("exceeds"), e.getMessage());
    }

    @Test
    void warnsWhenLockedWorldFactHasNoKeywords(@TempDir Path dir) throws Exception {
        Path root = dir.resolve("scenario");
        writeMinimalScenario(root);
        ObjectNode world = (ObjectNode) om.readTree(root.resolve("world/world.json").toFile());
        world.putArray("facts").addObject()
                .put("id", "f_lock")
                .put("text", "A locked truth")
                .put("lockedUntil", "n1")
                .putArray("keywords");
        om.writerWithDefaultPrettyPrinter().writeValue(root.resolve("world/world.json").toFile(), world);

        ValidationResult result = ScenarioValidator.validateDetailed(fs, root, om);
        assertTrue(result.getWarnings().stream().anyMatch(i -> "world_fact_locked_without_keywords".equals(i.code())),
                "锁定事实缺 keywords 应给出校验 warning: " + result.getWarnings());
    }

    @Test
    void rejectsPathTraversalAndUnsafeCharacterIds(@TempDir Path dir) throws Exception {
        Path root = dir.resolve("scenario");
        writeMinimalScenario(root);
        String malicious = "../../saves";
        Files.writeString(root.resolve("characters/c_hero/public.json"), """
                {"id":"%s","name":"Hero","publicName":"Hero","kind":"INDIVIDUAL","control":"PLAYER","templates":[],"data":{"role":"reporter","known":true}}
                """.formatted(malicious));
        Files.writeString(root.resolve("characters/c_hero/secret.json"), """
                {"id":"%s","trueName":"Hero","trueIdentity":"reporter","data":{"persona":"p","secrets":[],"items":[],"stats":{},"abilities":[],"constraints":[]},"beliefs":[]}
                """.formatted(malicious));

        ValidationResult result = ScenarioValidator.validateDetailed(fs, root, om);
        assertFalse(result.isValid());
        ValidationIssue issue = result.getErrors().stream()
                .filter(i -> "invalid_id".equals(i.code())).findFirst().orElseThrow();
        assertEquals("characters/c_hero/public.json", issue.path());
        assertEquals("id", issue.field());
    }

    @Test
    void aiCharacterAndNodeWarningsAreStructured(@TempDir Path dir) throws Exception {
        Path root = dir.resolve("scenario");
        writeMinimalScenario(root);
        Files.createDirectories(root.resolve("characters/c_npc"));
        Files.writeString(root.resolve("characters/c_npc/public.json"), """
                {"id":"c_npc","name":"NPC","publicName":"NPC","kind":"INDIVIDUAL","control":"AI","templates":[],"data":{"role":"clerk","known":true}}
                """);
        Files.writeString(root.resolve("characters/c_npc/secret.json"), """
                {"id":"c_npc","trueName":"NPC","trueIdentity":"clerk","data":{"persona":"","secrets":[],"items":[],"stats":{},"abilities":[],"constraints":[]},"beliefs":[]}
                """);
        Files.writeString(root.resolve("characters/c_npc/relations.jsonl"), "");
        // 去掉节点推进条件并添加线索
        ObjectNode arc = (ObjectNode) om.readTree(root.resolve("arcs/a_main/arc.json").toFile());
        ObjectNode node = (ObjectNode) arc.withArray("nodes").get(0);
        node.putArray("advanceAnyFlags");
        node.putArray("advanceOnLocation");
        node.putArray("advanceAnyKeywords");
        arc.putArray("clues").addObject().put("id", "cl_1").put("nodeId", "n1").put("content", "A clue");
        om.writerWithDefaultPrettyPrinter().writeValue(root.resolve("arcs/a_main/arc.json").toFile(), arc);

        ValidationResult result = ScenarioValidator.validateDetailed(fs, root, om);
        assertTrue(result.isValid());
        assertTrue(result.getWarnings().stream().anyMatch(i -> "character_agenda_missing".equals(i.code())
                && "characters/c_npc/secret.json".equals(i.path())));
        assertTrue(result.getWarnings().stream().anyMatch(i -> "node_advance_missing".equals(i.code())
                && "arcs/a_main/arc.json".equals(i.path())));
        assertTrue(result.getWarnings().stream().anyMatch(i -> "clue_node_unreachable_hint".equals(i.code())));
    }

    @Test
    void regionHierarchyValidatesParentReferenceAndCycles(@TempDir Path dir) throws Exception {
        Path root = dir.resolve("scenario");
        writeMinimalScenario(root);
        Path regionsDir = root.resolve("world/regions");
        Files.writeString(regionsDir.resolve("r_district.json"), """
                {"id":"r_district","name":"Old Town","parentId":"r_test","commonKnowledge":["Locals know the old streets"]}
                """);
        ValidationResult ok = ScenarioValidator.validateDetailed(fs, root, om);
        assertTrue(ok.isValid(), () -> "errors=" + ok.getErrors());

        // 未知父地区
        Files.writeString(regionsDir.resolve("r_district.json"), """
                {"id":"r_district","name":"Old Town","parentId":"r_missing","commonKnowledge":["Locals know the old streets"]}
                """);
        ValidationResult unknown = ScenarioValidator.validateDetailed(fs, root, om);
        ValidationIssue issue = unknown.getErrors().stream()
                .filter(i -> "region_unknown_parent".equals(i.code())).findFirst().orElseThrow();
        assertEquals("world/world.json", issue.path());
        assertTrue(issue.field().endsWith(".parentId"));

        // 父子成环
        Files.writeString(regionsDir.resolve("r_district.json"), """
                {"id":"r_district","name":"Old Town","parentId":"r_test","commonKnowledge":["Locals know the old streets"]}
                """);
        Files.writeString(regionsDir.resolve("r_test.json"), """
                {"id":"r_test","name":"Test Region","parentId":"r_district"}
                """);
        ValidationResult cycle = ScenarioValidator.validateDetailed(fs, root, om);
        assertTrue(cycle.getErrors().stream().anyMatch(i -> "region_parent_cycle".equals(i.code())));

        // 自己当自己的父地区
        Files.writeString(regionsDir.resolve("r_district.json"), """
                {"id":"r_district","name":"Old Town","parentId":"r_test","commonKnowledge":["Locals know the old streets"]}
                """);
        Files.writeString(regionsDir.resolve("r_test.json"), """
                {"id":"r_test","name":"Test Region","parentId":"r_test"}
                """);
        ValidationResult self = ScenarioValidator.validateDetailed(fs, root, om);
        assertTrue(self.getErrors().stream().anyMatch(i -> "region_parent_self".equals(i.code())));
    }

    @Test
    void inlineWorldRegionsAndFactionsAreRejected(@TempDir Path dir) throws Exception {
        Path root = dir.resolve("scenario");
        writeMinimalScenario(root);
        Files.writeString(root.resolve("world/world.json"), """
                {"regions":[{"id":"r_legacy","name":"Legacy"}],"facts":[],"docs":{"world":"world/overview.md"}}
                """);
        ValidationResult inlineRegion = ScenarioValidator.validateDetailed(fs, root, om);
        assertTrue(inlineRegion.getErrors().stream().anyMatch(i -> "inline_regions_unsupported".equals(i.code())));

        Files.writeString(root.resolve("world/world.json"), """
                {"factions":[{"id":"f_legacy","name":"Legacy"}],"facts":[],"docs":{"world":"world/overview.md"}}
                """);
        ValidationResult inlineFaction = ScenarioValidator.validateDetailed(fs, root, om);
        assertTrue(inlineFaction.getErrors().stream().anyMatch(i -> "inline_factions_unsupported".equals(i.code())));
    }

    @Test
    void splitRegionAndFactionFilesAreMergedWithHierarchyAndDocs(@TempDir Path dir) throws Exception {
        Path root = dir.resolve("scenario");
        writeMinimalScenario(root);
        Files.createDirectories(root.resolve("world/regions"));
        Files.createDirectories(root.resolve("world/factions"));
        Files.writeString(root.resolve("world/regions/r_germany.json"), """
                {"id":"r_germany","name":"Germany","commonKnowledge":["Federal republic in Central Europe","Autobahns connect major cities"]}
                """);
        Files.writeString(root.resolve("world/regions/r_berlin.json"), """
                {"id":"r_berlin","name":"Berlin","parentId":"r_germany","currency":"Euro","commonKnowledge":["Capital of Germany","Known for its districts"]}
                """);
        Files.writeString(root.resolve("world/factions/f_guild.json"), """
                {"id":"f_guild","name":"Dock Guild","commonKnowledge":["Controls cargo permits","Runs the old harbor"]}
                """);
        Files.writeString(root.resolve("world/regions/r_germany.md"), "# Region: Germany\n");
        Files.writeString(root.resolve("world/regions/r_berlin.md"), "# Region: Berlin\n");
        Files.writeString(root.resolve("world/factions/f_guild.md"), "# Faction: Dock Guild\n");
        // 起点改用拆分文件中的地区
        ObjectNode manifest = (ObjectNode) om.readTree(root.resolve("scenario.json").toFile());
        ((ObjectNode) manifest.get("entry")).put("location", "r_berlin");
        om.writerWithDefaultPrettyPrinter().writeValue(root.resolve("scenario.json").toFile(), manifest);

        ScenarioPackage pkg = ScenarioPackage.read(fs, root, om);
        assertTrue(pkg.getWorld().getRegions().stream()
                .anyMatch(r -> "r_berlin".equals(r.getId()) && "r_germany".equals(r.getParentId())
                        && "Euro".equals(r.getCurrency())));
        assertTrue(pkg.getWorld().getFactions().stream().anyMatch(f -> "f_guild".equals(f.getId())));
        assertEquals("world/regions/r_berlin.md", pkg.getWorld().getDocs().getRegions().get("r_berlin"));
        assertEquals("world/factions/f_guild.md", pkg.getWorld().getDocs().getFactions().get("f_guild"));

        ValidationResult valid = ScenarioValidator.validateDetailed(fs, root, om);
        assertTrue(valid.isValid(), () -> "errors=" + valid.getErrors());

        // 拆分文件与主文件重复 ID 应被校验器发现
        Files.writeString(root.resolve("world/regions/r_test_dup.json"), """
                {"id":"r_test","name":"Duplicate Test","commonKnowledge":["Duplicate id should fail"]}
                """);
        ValidationResult dup = ScenarioValidator.validateDetailed(fs, root, om);
        assertTrue(dup.getErrors().stream().anyMatch(i -> "duplicate_region".equals(i.code())));
    }

    @Test
    void repositoryScenarioValidatesWithStructuredResult() {
        ValidationResult result = ScenarioValidator.validateDetailed(fs, Paths.get("scenarios/timecop_1924"), om);
        assertTrue(result.isValid(), () -> "Expected sample scenario to be valid, errors=" + result.getErrors());
        assertNotNull(result.getWarnings());
        assertTrue(result.getWarnings().stream().allMatch(i -> "warning".equals(i.severity()) && !i.message().isBlank()));
    }

    @Test
    void characterRegionIdMustReferenceExistingWorldRegion(@TempDir Path dir) throws Exception {
        Path root = dir.resolve("scenario");
        writeMinimalScenario(root);
        Path pubFile = root.resolve("characters/c_hero/public.json");
        ObjectNode pub = (ObjectNode) om.readTree(pubFile.toFile());
        ((ObjectNode) pub.get("data")).put("regionId", "r_test");
        om.writerWithDefaultPrettyPrinter().writeValue(pubFile.toFile(), pub);
        ValidationResult ok = ScenarioValidator.validateDetailed(fs, root, om);
        assertTrue(ok.isValid(), () -> "errors=" + ok.getErrors());

        ((ObjectNode) pub.get("data")).put("regionId", "r_missing");
        om.writerWithDefaultPrettyPrinter().writeValue(pubFile.toFile(), pub);
        ValidationResult badPub = ScenarioValidator.validateDetailed(fs, root, om);
        ValidationIssue pubIssue = badPub.getErrors().stream()
                .filter(i -> "unknown_character_region".equals(i.code())).findFirst().orElseThrow();
        assertEquals("characters/c_hero/public.json", pubIssue.path());
        assertEquals("data.regionId", pubIssue.field());

        ((ObjectNode) pub.get("data")).put("regionId", "r_test");
        om.writerWithDefaultPrettyPrinter().writeValue(pubFile.toFile(), pub);
        Path secFile = root.resolve("characters/c_hero/secret.json");
        ObjectNode sec = (ObjectNode) om.readTree(secFile.toFile());
        ((ObjectNode) sec.get("data")).put("regionId", "r_missing_secret");
        om.writerWithDefaultPrettyPrinter().writeValue(secFile.toFile(), sec);
        ValidationResult badSec = ScenarioValidator.validateDetailed(fs, root, om);
        ValidationIssue secIssue = badSec.getErrors().stream()
                .filter(i -> "unknown_character_region".equals(i.code())).findFirst().orElseThrow();
        assertEquals("characters/c_hero/secret.json", secIssue.path());
        assertEquals("data.regionId", secIssue.field());
    }

    @Test
    void validatesCombatActionsAndRejectsMalformedFormulasAndReferences(@TempDir Path dir) throws Exception {
        Path root = dir.resolve("scenario");
        writeMinimalScenario(root);
        Path manifestFile = root.resolve("scenario.json");
        ObjectNode manifest = (ObjectNode) om.readTree(manifestFile.toFile());
        ObjectNode valid = manifest.putArray("combatActions").addObject();
        valid.put("id", "power_strike");
        valid.put("name", "Power Strike");
        valid.put("targetMode", "SINGLE_OPPONENT");
        valid.put("condition", "all(hp > 0, target.hp < 20, hasStatus(\"focused\"))");
        ObjectNode allReq = valid.putArray("requirements").addObject();
        allReq.put("type", "ALL");
        allReq.putArray("requirements").addObject().put("type", "HAS_STATUS").put("statusId", "focused");
        allReq.withArray("requirements").addObject().put("type", "NOT")
                .set("requirement", om.createObjectNode().put("type", "HP_AT_MOST").put("hp", 10));
        valid.putObject("check").put("attribute", "attack").put("formula", "1d20")
                .put("dc", 12).put("modifier", 1).put("reason", "power strike");
        valid.putArray("effects").addObject().put("type", "DAMAGE").put("target", "TARGET")
                .put("formula", "(1d6 + magical) * 2");
        om.writerWithDefaultPrettyPrinter().writeValue(manifestFile.toFile(), manifest);

        ValidationResult ok = ScenarioValidator.validateDetailed(fs, root, om);
        assertTrue(ok.isValid(), () -> "valid combat action should pass, errors=" + ok.getErrors());

        ObjectNode bad = manifest.withArray("combatActions").addObject();
        bad.put("id", "power_strike");
        bad.put("targetMode", "WRONG");
        bad.put("condition", "hp > 1d6");
        bad.put("unknownKey", true);
        bad.putArray("requirements").addObject().put("type", "HAS_STATUS");
        bad.withArray("requirements").addObject().put("type", "ANY").putArray("requirements");
        bad.putObject("check").put("attribute", "attack").put("formula", "1d20")
                .put("dc", -1).put("modifier", 1001);
        bad.putArray("effects").addObject().put("type", "DAMAGE").put("formula", "roll()");
        bad.withArray("effects").addObject().put("type", "ADD_STATUS").put("target", "SELF");
        manifest.withArray("combatActions").addObject();
        om.writerWithDefaultPrettyPrinter().writeValue(manifestFile.toFile(), manifest);

        ValidationResult result = ScenarioValidator.validateDetailed(fs, root, om);
        assertFalse(result.isValid());
        for (String code : List.of("combat_action_duplicate_id", "combat_action_invalid_target_mode",
                "combat_action_invalid_requirement", "combat_action_invalid_check",
                "combat_action_invalid_effect", "combat_action_invalid_formula",
                "combat_action_missing_id", "unknown_field")) {
            assertTrue(result.getErrors().stream().anyMatch(i -> code.equals(i.code())),
                    "expected error " + code + ", got " + result.getErrors());
        }
        assertTrue(result.getErrors().stream().anyMatch(i -> "combat_action_invalid_formula".equals(i.code())
                && i.field().equals("combatActions[1].condition")));
        assertTrue(result.getErrors().stream().anyMatch(i -> "combat_action_invalid_formula".equals(i.code())
                && i.field().equals("combatActions[1].effects[0].formula")));
    }
}
