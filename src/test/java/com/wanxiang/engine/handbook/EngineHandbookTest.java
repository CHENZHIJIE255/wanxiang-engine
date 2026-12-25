package com.wanxiang.engine.handbook;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.wanxiang.engine.scenario.Extensible;
import com.wanxiang.engine.scenario.FieldRule;
import com.wanxiang.engine.scenario.HandbookDoc;
import com.wanxiang.engine.scenario.ValidationCode;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/** 引擎百科 drift 守卫：注解/反射字段、校验错误码、引用完整性与双语完整性。 */
class EngineHandbookTest {

    private final EngineHandbook handbook = EngineHandbook.load();

    @Test
    void loadsAnnotatedModelFieldsAndCoreDocsWithCompleteBilingualMetadata() {
        assertTrue(handbook.size() > 350, "unexpectedly small handbook: " + handbook.size());
        assertTrue(handbook.categoryCounts().getOrDefault("error", 0) > 100);
        assertTrue(handbook.categoryCounts().getOrDefault("field", 0) > 200);
        assertTrue(handbook.categoryCounts().getOrDefault("pipeline", 0) >= 10);
        assertTrue(handbook.categoryCounts().getOrDefault("secret", 0) >= 4);
        assertTrue(handbook.categoryCounts().getOrDefault("constraint", 0) >= 15);
        for (HandbookEntry entry : handbook.all()) {
            assertFalse(entry.title("zh-CN").isBlank(), entry.id() + " missing zh-CN title");
            assertFalse(entry.title("en").isBlank(), entry.id() + " missing en title");
            assertFalse(entry.summary("zh-CN").isBlank(), entry.id() + " missing zh-CN summary");
            assertFalse(entry.summary("en").isBlank(), entry.id() + " missing en summary");
            assertFalse(entry.audience().isEmpty(), entry.id() + " missing audience");
        }
        for (HandbookEntry entry : handbook.fieldEntries()) {
            assertNotNull(entry.owner(), entry.id() + " missing owner");
            assertNotNull(entry.field(), entry.id() + " missing field");
            assertFalse(entry.scope().isBlank(), entry.id() + " missing scope");
            assertFalse(entry.writeStage().isBlank(), entry.id() + " missing stage");
            assertFalse(entry.type().isBlank(), entry.id() + " missing type");
            assertNotNull(entry.requirement(), entry.id() + " missing requirement");
            assertEquals("fields." + entry.owner() + "." + entry.field(), entry.id());
        }
    }

    @Test
    void reflectionUsesJsonPropertyNamesAndInfersMapAndNestedTypes() {
        assertEquals("field", handbook.byId("fields.arc.endingRule.in").orElseThrow().category());
        assertEquals("arc.endingRule", handbook.byId("fields.arc.endingRule.in").orElseThrow().owner());
        assertTrue(handbook.byId("fields.scenario.promptExtras.character_agent").isPresent());
        assertTrue(handbook.byId("fields.template.data.default").isPresent());
        assertEquals("map(string, boolean)", handbook.byId("fields.world.anchorEffects.flags").orElseThrow().type());
        assertEquals("map(string, number)", handbook.byId("fields.world.anchorEffects.affinity").orElseThrow().type());
        assertEquals("array(array(string))", handbook.byId("fields.arc.endingRule.evidenceAll").orElseThrow().type());
        assertEquals("array(string)", handbook.byId("fields.arc.endingRule.evidenceAny").orElseThrow().type());
        assertEquals("map(string, any)", handbook.byId("fields.extensible.extra").orElseThrow().type());
        assertTrue(handbook.byId("fields.extensible.unknownFields").isEmpty(), "JsonIgnore unknownFields must not become a field entry");
        assertTrue(handbook.findFields("lockedUntil").stream().anyMatch(e -> e.id().equals("fields.world.fact.lockedUntil")));
        assertTrue(handbook.findFields("world.fact.lockedUntil").stream().anyMatch(e -> e.id().equals("fields.world.fact.lockedUntil")));
    }

    @Test
    void fieldRulesDriveRequirementLimitsAndAllowedValues() throws Exception {
        // 已知不一致修复：secrets 是校验 warning，不再是 required error
        HandbookEntry secrets = handbook.byId("fields.character.secretData.secrets").orElseThrow();
        assertEquals(Requirement.WARNING, secrets.requirement());
        assertTrue(secrets.errorCodes().contains("character_secrets_missing"));
        assertEquals(Requirement.ERROR, handbook.byId("fields.scenario.name").orElseThrow().requirement());
        assertTrue(handbook.byId("fields.world.region.id").orElseThrow().limits("en").stream()
                .anyMatch(l -> l.startsWith("ID:")));
        assertTrue(handbook.byId("fields.world.region.name").orElseThrow().limits("en").stream()
                .anyMatch(l -> l.contains("maxLength: 64")));
        assertTrue(handbook.byId("fields.character.public.control").orElseThrow().limits("en").stream()
                .anyMatch(l -> l.contains("allowedValues:") && l.contains("PLAYER") && l.contains("AI")));
        HandbookEntry controlEntry = handbook.byId("fields.character.public.control").orElseThrow();
        assertEquals("enum", controlEntry.type());
        assertEquals(List.of("PLAYER", "AI"), controlEntry.allowedValues());
        assertEquals(List.of("CORE_WORLDVIEW", "CURRENT", "COMMON"),
                handbook.byId("fields.character.belief.layer").orElseThrow().allowedValues());

        for (Class<?> cls : HandbookModels.CLASSES) {
            HandbookDoc doc = cls.getAnnotation(HandbookDoc.class);
            if (doc == null) continue;
            String owner = doc.value().substring("fields/".length()).replace('/', '.');
            for (Field field : cls.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers()) || field.isSynthetic()) continue;
                if (field.isAnnotationPresent(JsonIgnore.class)) continue;
                JsonProperty jp = field.getAnnotation(JsonProperty.class);
                String jsonName = jp != null && !jp.value().isBlank() ? jp.value() : field.getName();
                HandbookEntry entry = handbook.byId("fields." + owner + "." + jsonName).orElseThrow();
                FieldRule rule = field.getAnnotation(FieldRule.class);
                if (rule == null) {
                    assertEquals(Requirement.OPTIONAL, entry.requirement(), entry.id());
                    continue;
                }
                if (rule.required() == ValidationCode.NONE) {
                    assertEquals(Requirement.OPTIONAL, entry.requirement(), entry.id());
                } else {
                    Requirement expected = rule.required().isWarning() ? Requirement.WARNING : Requirement.ERROR;
                    assertEquals(expected, entry.requirement(), entry.id());
                    assertTrue(entry.errorCodes().contains(rule.required().code()),
                            entry.id() + " errorCodes must include required code " + rule.required().code());
                }
                if (rule.idFormat()) {
                    assertTrue(entry.limits("zh-CN").stream().anyMatch(l -> l.startsWith("ID：")), entry.id());
                    assertTrue(entry.limits("en").stream().anyMatch(l -> l.startsWith("ID:")), entry.id());
                }
                if (rule.maxLength() > 0) {
                    assertTrue(entry.limits("en").stream().anyMatch(l -> l.contains("maxLength: " + rule.maxLength())), entry.id());
                    assertTrue(entry.errorCodes().contains(rule.maxLengthCode().code()), entry.id());
                }
                if (rule.allowedValues().length > 0) {
                    assertEquals(List.of(rule.allowedValues()), entry.allowedValues(), entry.id());
                    assertTrue(entry.limits("en").stream().anyMatch(l -> Arrays.stream(rule.allowedValues()).allMatch(l::contains)), entry.id());
                    assertTrue(entry.errorCodes().contains(rule.allowedValuesCode().code()), entry.id());
                }
            }
        }
    }

    @Test
    void everyAnnotatedOrExtensibleScenarioModelClassIsRegisteredAndAnnotated() throws Exception {
        List<Class<?>> discovered = new ArrayList<>();
        try (Stream<Path> files = Files.list(Path.of("src/main/java/com/wanxiang/engine/scenario"))) {
            for (Path file : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                String name = file.getFileName().toString().replace(".java", "");
                Class<?> top = Class.forName("com.wanxiang.engine.scenario." + name);
                collectModelClasses(top, discovered);
            }
        }
        Set<Class<?>> registered = new LinkedHashSet<>(HandbookModels.CLASSES);
        assertEquals(registered.size(), HandbookModels.CLASSES.size(), "duplicate classes in HandbookModels");
        for (Class<?> cls : discovered) {
            assertTrue(cls.isAnnotationPresent(HandbookDoc.class),
                    cls.getName() + " extends Extensible (or is annotated) but lacks @HandbookDoc");
            assertTrue(registered.contains(cls), cls.getName() + " is missing from HandbookModels.CLASSES");
        }
        for (Class<?> cls : HandbookModels.CLASSES) {
            assertTrue(cls.isAnnotationPresent(HandbookDoc.class), cls.getName() + " lacks @HandbookDoc");
            assertTrue(discovered.contains(cls), cls.getName() + " is registered but not discovered");
        }
    }

    private static void collectModelClasses(Class<?> cls, List<Class<?>> out) {
        if (cls.isAnnotationPresent(HandbookDoc.class) || Extensible.class.isAssignableFrom(cls)) {
            if (!cls.isInterface() && !cls.isEnum() && !cls.isAnonymousClass()) out.add(cls);
        }
        for (Class<?> nested : cls.getDeclaredClasses()) collectModelClasses(nested, out);
    }

    @Test
    void handbookErrorEntriesExactlyMatchValidationCodeRegistry() {
        Set<String> registry = new LinkedHashSet<>();
        for (ValidationCode code : ValidationCode.values()) {
            if (code != ValidationCode.NONE) registry.add(code.code());
        }
        Set<String> documented = new LinkedHashSet<>();
        for (HandbookEntry entry : handbook.all()) {
            if (!entry.id().startsWith("errors.")) continue;
            String code = entry.id().substring("errors.".length());
            assertTrue(documented.add(code), "duplicate handbook error entry: " + code);
            ValidationCode value = ValidationCode.byCode(code);
            assertEquals(value.isWarning() ? "warning" : "error", entry.severity(), code + " severity mismatch");
            assertEquals(value.relatedDocs(), entry.related(), code + " related docs mismatch");
        }
        Set<String> missing = new LinkedHashSet<>(registry);
        missing.removeAll(documented);
        Set<String> stale = new LinkedHashSet<>(documented);
        stale.removeAll(registry);
        assertTrue(missing.isEmpty(), "ValidationCode entries missing from handbook/errors.md: " + missing);
        assertTrue(stale.isEmpty(), "stale handbook error entries not in ValidationCode: " + stale);
        assertEquals(registry.size(), documented.size());
        assertTrue(handbook.forErrorCode("unknown_field").isPresent());
        assertEquals("warning", handbook.forErrorCode("world_doc_missing").orElseThrow().severity());
        assertEquals("error", handbook.forErrorCode("unknown_field").orElseThrow().severity());
        assertEquals("error", handbook.forErrorCode("ending_rules_missing").orElseThrow().severity());
    }

    @Test
    void searchesErrorsAndFieldsDeterministically() {
        List<HandbookEntry> locked = handbook.search("lockedUntil", null, null, 10);
        assertFalse(locked.isEmpty());
        assertEquals("fields.world.fact.lockedUntil", locked.get(0).id());
        List<HandbookEntry> err = handbook.search("unknown_field", "error", null, 5);
        assertEquals("errors.unknown_field", err.get(0).id());
        assertEquals(1, handbook.search("unknown_field", "error", null, 5).size());
        assertTrue(handbook.search("nonexistent-term-xyz", null, null, 5).isEmpty());
        assertTrue(handbook.search("", null, null, 5).isEmpty());
        assertTrue(handbook.search("runtime", "pipeline", "runtime", 5).stream().allMatch(e -> e.audience().contains("runtime")));
    }

    @Test
    void searchHandlesNaturalChineseQueriesWithCjkBigrams() {
        List<HandbookEntry> hits = handbook.search("角色秘密怎么防止泄露", null, null, 10);
        assertFalse(hits.isEmpty(), "natural Chinese query should match via CJK bigrams");
        assertTrue(hits.stream().anyMatch(e -> e.id().startsWith("secrets.")
                        || e.id().startsWith("fields.character.secret")),
                "expected secret-related hits, got: " + hits.stream().map(HandbookEntry::id).toList());
    }

    @Test
    void assembledIndexMatchesCommittedSnapshot() throws Exception {
        StringBuilder sb = new StringBuilder("# EngineHandbook index snapshot (sorted entry ids)\n");
        handbook.all().stream().sorted(java.util.Comparator.comparing(HandbookEntry::id))
                .forEach(e -> sb.append(e.id()).append('\n'));
        try (java.io.InputStream in = new org.springframework.core.io.ClassPathResource("handbook-snapshot.txt").getInputStream()) {
            String expected = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
            assertEquals(expected, sb.toString(), "handbook index snapshot mismatch; update src/test/resources/handbook-snapshot.txt if intentional");
        }
    }

    @Test
    void localeFilesAreSeparatedAndContainNoRawAnglePlaceholders() throws Exception {
        Path root = Path.of("src/main/resources/handbook");
        Pattern rawTag = Pattern.compile("<[^>\\n]+>");
        List<Path> files;
        try (Stream<Path> walk = Files.walk(root)) {
            files = walk.filter(Files::isRegularFile).filter(p -> p.toString().endsWith(".md")).toList();
        }
        assertFalse(files.isEmpty());
        for (Path file : files) {
            String rel = root.relativize(file).toString().replace('\\', '/');
            assertTrue(rel.startsWith("zh-CN/") || rel.startsWith("en/"), "handbook file must be in a locale folder: " + rel);
            String text = Files.readString(file);
            assertFalse(Pattern.compile("(?m)^[a-z_]+_(zh|en):").matcher(text).find(),
                    "localized key suffix must not remain in locale file: " + rel);
            assertFalse(rawTag.matcher(text).find(),
                    "raw angle-bracket placeholder/tag can be swallowed by Markdown rendering in " + rel);
        }
        for (HandbookEntry entry : handbook.all()) {
            List<String> texts = new ArrayList<>();
            texts.add(entry.title("zh-CN"));
            texts.add(entry.title("en"));
            texts.add(entry.summary("zh-CN"));
            texts.add(entry.summary("en"));
            texts.add(entry.body("zh-CN"));
            texts.add(entry.body("en"));
            texts.addAll(entry.limits("zh-CN"));
            texts.addAll(entry.limits("en"));
            texts.addAll(entry.consequences("zh-CN"));
            texts.addAll(entry.consequences("en"));
            for (String text : texts) {
                assertFalse(rawTag.matcher(text == null ? "" : text).find(),
                        "rendered handbook text has raw angle token: " + entry.id() + " -> " + text);
            }
        }
    }

    @Test
    void constraintDocsProvideBilingualConsequencesAndCorrectSeverityWording() {
        for (HandbookEntry entry : handbook.all()) {
            if (!"constraint".equals(entry.category())) continue;
            assertFalse(entry.consequences("zh-CN").isEmpty(), entry.id() + " missing zh-CN consequence");
            assertFalse(entry.consequences("en").isEmpty(), entry.id() + " missing en consequence");
        }
        HandbookEntry common = handbook.byId("constraints.common_knowledge").orElseThrow();
        assertTrue(common.summary("en").contains("not a blocking error"), common.summary("en"));
        assertTrue(common.consequences("en").stream().anyMatch(c -> c.contains("warning")), common.consequences("en").toString());
        HandbookEntry docs = handbook.byId("constraints.world_docs").orElseThrow();
        assertTrue(docs.summary("en").contains("docs.items defines item keys"), docs.summary("en"));
        assertTrue(docs.consequences("en").stream().anyMatch(c -> c.contains("world_doc_missing")), docs.consequences("en").toString());
        HandbookEntry ids = handbook.byId("constraints.unique_ids").orElseThrow();
        assertTrue(ids.related().stream().anyMatch(r -> r.startsWith("fields.")), ids.related().toString());
    }
}
