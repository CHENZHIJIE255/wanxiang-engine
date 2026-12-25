package com.wanxiang.engine.handbook;

import com.wanxiang.engine.scenario.Extensible;
import com.wanxiang.engine.scenario.HandbookDoc;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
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
        assertEquals(120, handbook.categoryCounts().getOrDefault("error", 0));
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
            assertNotNull(entry.required(), entry.id() + " missing required");
            assertEquals("fields." + entry.owner() + "." + entry.field(), entry.id());
        }
    }

    @Test
    void reflectionUsesJsonPropertyNamesAndInfersMapAndNestedTypes() {
        assertEquals("field", handbook.byId("fields.arc.endingRule.in").orElseThrow().category());
        assertEquals("arc.endingRule", handbook.byId("fields.arc.endingRule.in").orElseThrow().owner());
        assertTrue(handbook.byId("fields.scenario.promptExtras.character_agent").isPresent());
        assertTrue(handbook.byId("fields.template.data.default").isPresent());
        assertEquals("map<string,boolean>", handbook.byId("fields.world.anchorEffects.flags").orElseThrow().type());
        assertEquals("map<string,number>", handbook.byId("fields.world.anchorEffects.affinity").orElseThrow().type());
        assertEquals("array<array<string>>", handbook.byId("fields.arc.endingRule.evidenceAll").orElseThrow().type());
        assertEquals("array<string>", handbook.byId("fields.arc.endingRule.evidenceAny").orElseThrow().type());
        assertEquals("map<string,any>", handbook.byId("fields.extensible.extra").orElseThrow().type());
        assertTrue(handbook.byId("fields.extensible.unknownFields").isEmpty(), "JsonIgnore unknownFields must not become a field entry");
        assertTrue(handbook.findFields("lockedUntil").stream().anyMatch(e -> e.id().equals("fields.world.fact.lockedUntil")));
        assertTrue(handbook.findFields("world.fact.lockedUntil").stream().anyMatch(e -> e.id().equals("fields.world.fact.lockedUntil")));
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
    void everyValidatorErrorAndWarningCodeHasExactlyOneHandbookEntry() throws Exception {
        Set<String> codes = new LinkedHashSet<>();
        Pattern p = Pattern.compile("c\\.(?:error|warn)\\(\"([a-z0-9_]+)\"");
        List<Path> sources = List.of(
                Path.of("src/main/java/com/wanxiang/engine/service/scenario/ScenarioValidator.java"),
                Path.of("src/main/java/com/wanxiang/engine/service/scenario/ScenarioWorldValidator.java"),
                Path.of("src/main/java/com/wanxiang/engine/service/scenario/ScenarioCharacterValidator.java"),
                Path.of("src/main/java/com/wanxiang/engine/service/scenario/ScenarioArcValidator.java"),
                Path.of("src/main/java/com/wanxiang/engine/service/scenario/ScenarioValidationSupport.java"));
        for (Path source : sources) {
            Matcher m = p.matcher(Files.readString(source));
            while (m.find()) {
                if (!m.group(1).equals("duplicate_")) codes.add(m.group(1));
            }
        }
        for (String label : List.of("region", "faction")) {
            codes.add(label + "_missing_id");
            codes.add(label + "_missing_name");
            codes.add(label + "_name_too_long");
            codes.add(label + "_common_knowledge_missing");
            codes.add("duplicate_" + label);
        }
        Set<String> documented = new LinkedHashSet<>();
        for (HandbookEntry entry : handbook.all()) {
            if (entry.id().startsWith("errors.")) documented.add(entry.id().substring("errors.".length()));
        }
        Set<String> missing = new LinkedHashSet<>(codes);
        missing.removeAll(documented);
        Set<String> stale = new LinkedHashSet<>(documented);
        stale.removeAll(codes);
        assertTrue(missing.isEmpty(), "validator codes missing from handbook/errors.md: " + missing);
        assertTrue(stale.isEmpty(), "stale handbook error entries not emitted by validators: " + stale);
        assertTrue(handbook.forErrorCode("unknown_field").isPresent());
        assertEquals("warning", handbook.forErrorCode("world_doc_missing").orElseThrow().severity());
        assertEquals("error", handbook.forErrorCode("unknown_field").orElseThrow().severity());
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
    void assembledIndexMatchesCommittedSnapshot() throws Exception {
        StringBuilder sb = new StringBuilder("# EngineHandbook index snapshot (id|category|type|required|severity)\n");
        handbook.all().stream().sorted(java.util.Comparator.comparing(HandbookEntry::id)).forEach(e ->
                sb.append(e.id()).append('|').append(e.category()).append('|')
                        .append(e.type() == null ? "" : e.type()).append('|')
                        .append(e.required() == null ? "" : e.required()).append('|')
                        .append(e.severity() == null ? "" : e.severity()).append('\n'));
        try (java.io.InputStream in = new org.springframework.core.io.ClassPathResource("handbook-snapshot.txt").getInputStream()) {
            String expected = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
            assertEquals(expected, sb.toString(), "handbook index snapshot mismatch; update src/test/resources/handbook-snapshot.txt if intentional");
        }
    }
}
