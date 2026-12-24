package com.wanxiang.engine.service.scenario;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanxiang.engine.service.scenario.ScenarioArchiveService;
import com.wanxiang.engine.service.store.LocalFileStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;

class ScenarioArchiveServiceTest {

    private static final com.wanxiang.engine.service.store.FileStore FS = new LocalFileStore();

    private final ObjectMapper om = new ObjectMapper();

    private void writeScenario(Path root) throws Exception {
        Files.createDirectories(root.resolve("world"));
        Files.createDirectories(root.resolve("characters/c_hero"));
        Files.createDirectories(root.resolve("arcs/a_main"));
        Files.writeString(root.resolve("scenario.json"),
                "{\"scenarioId\":\"s_test\",\"name\":\"Test Scenario\",\"playerId\":\"c_hero\",\"startArc\":\"a_main\",\"entry\":{\"location\":\"r_test\"}}");
        Files.writeString(root.resolve("world/world.json"),
                "{\"regions\":[{\"id\":\"r_test\",\"name\":\"Test Region\"}]}");
        Files.writeString(root.resolve("characters/c_hero/card.json"),
                "{\"id\":\"c_hero\",\"name\":\"Hero\",\"control\":\"PLAYER\"}");
        Files.writeString(root.resolve("arcs/a_main/arc.json"),
                "{\"id\":\"a_main\",\"title\":\"Main\",\"kind\":\"MAIN\",\"nodes\":[{\"id\":\"n1\",\"ord\":1,\"scene\":\"Start\",\"options\":[{\"kind\":\"talk\",\"text\":\"Look around\"}]}]}");
    }

    @Test
    void zipExportExtractAndValidateRoundTrip(@TempDir Path dir) throws Exception {
        Path root = dir.resolve("scenario");
        writeScenario(root);
        byte[] zip = FileScenarioPackageStore.zipDirectoryStatic(root);
        Path target = dir.resolve("extracted");
        FileScenarioPackageStore.extractZipStatic(zip, target);
        Path found = FileScenarioPackageStore.findScenarioRootStatic(target);
        assertEquals("Test Scenario", ScenarioArchiveService.validateScenario(FS, found, om));
        assertTrue(Files.exists(found.resolve("world/world.json")));
    }

    @Test
    void structuredCharacterPublicAndSecretAreAccepted(@TempDir Path dir) throws Exception {
        Path root = dir.resolve("scenario");
        writeScenario(root);
        Files.delete(root.resolve("characters/c_hero/card.json"));
        Files.writeString(root.resolve("characters/c_hero/public.json"),
                "{\"id\":\"c_hero\",\"name\":\"Hero\",\"publicName\":\"Hero\",\"kind\":\"INDIVIDUAL\",\"control\":\"PLAYER\",\"data\":{\"role\":\"reporter\"}}");
        Files.writeString(root.resolve("characters/c_hero/secret.json"),
                "{\"id\":\"c_hero\",\"trueName\":\"Hero\",\"trueIdentity\":\"agent\",\"data\":{},\"beliefs\":[]}");
        Files.writeString(root.resolve("characters/c_hero/relations.jsonl"), "");
        assertEquals("Test Scenario", ScenarioArchiveService.validateScenario(FS, root, om));
        // 只有 public.json 没有 secret.json 视为不完整
        Files.delete(root.resolve("characters/c_hero/secret.json"));
        assertThrows(IllegalArgumentException.class, () -> ScenarioArchiveService.validateScenario(FS, root, om));
    }

    @Test
    void wrappedSingleTopFolderIsAccepted(@TempDir Path dir) throws Exception {
        Path outer = dir.resolve("ziproot");
        Path inner = outer.resolve("my-scenario");
        writeScenario(inner);
        byte[] zip = FileScenarioPackageStore.zipDirectoryStatic(outer);
        Path target = dir.resolve("extracted");
        FileScenarioPackageStore.extractZipStatic(zip, target);
        Path found = FileScenarioPackageStore.findScenarioRootStatic(target);
        assertEquals("Test Scenario", ScenarioArchiveService.validateScenario(FS, found, om));
    }

    @Test
    void zipSlipEntryIsRejected(@TempDir Path dir) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(bytes)) {
            zos.putNextEntry(new ZipEntry("../evil.txt"));
            zos.write("bad".getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
        }
        Path target = dir.resolve("extracted");
        assertThrows(IllegalArgumentException.class,
                () -> FileScenarioPackageStore.extractZipStatic(bytes.toByteArray(), target));
        assertFalse(Files.exists(dir.resolve("evil.txt")));
    }

    @Test
    void missingRequiredFilesRejected(@TempDir Path dir) throws Exception {
        Files.writeString(dir.resolve("scenario.json"), "{\"name\":\"Broken\",\"playerId\":\"c_hero\"}");
        assertThrows(IllegalArgumentException.class,
                () -> ScenarioArchiveService.validateScenario(FS, dir, om));
    }

    @Test
    void invalidEntryLocationAndDuplicateTemplateIdRejected(@TempDir Path dir) throws Exception {
        Path root = dir.resolve("scenario");
        writeScenario(root);
        Files.writeString(root.resolve("world/world.json"), "{\"regions\":[]}");
        IllegalArgumentException entryErr = assertThrows(IllegalArgumentException.class,
                () -> ScenarioArchiveService.validateScenario(FS, root, om));
        assertTrue(entryErr.getMessage().contains("entry.location"));

        writeScenario(root);
        Files.createDirectories(root.resolve("templates"));
        Files.writeString(root.resolve("templates/a.json"),
                "{\"id\":\"t_dup\",\"name\":\"A\",\"data\":{\"transientBase\":true}}");
        Files.writeString(root.resolve("templates/b.json"),
                "{\"id\":\"t_dup\",\"name\":\"B\",\"data\":{\"transientBase\":true}}");
        IllegalArgumentException tplErr = assertThrows(IllegalArgumentException.class,
                () -> ScenarioArchiveService.validateScenario(FS, root, om));
        assertTrue(tplErr.getMessage().contains("Duplicate template ID"));
    }

    @Test
    void overlongTemplateIdAndMissingRelationTargetRejected(@TempDir Path dir) throws Exception {
        Path root = dir.resolve("scenario");
        writeScenario(root);
        Files.createDirectories(root.resolve("templates"));
        Files.writeString(root.resolve("templates/long.json"),
                "{\"id\":\"t_this_id_is_way_too_long\",\"name\":\"Long\",\"data\":{\"transientBase\":true}}");
        IllegalArgumentException idErr = assertThrows(IllegalArgumentException.class,
                () -> ScenarioArchiveService.validateScenario(FS, root, om));
        assertTrue(idErr.getMessage().contains("exceeds 16 characters"));

        deleteTree(root.resolve("templates"));
        Path charDir = root.resolve("characters/c_hero");
        Files.delete(charDir.resolve("card.json"));
        Files.writeString(charDir.resolve("public.json"),
                "{\"id\":\"c_hero\",\"name\":\"Hero\",\"publicName\":\"Hero\",\"kind\":\"INDIVIDUAL\",\"control\":\"PLAYER\",\"data\":{\"role\":\"reporter\"}}");
        Files.writeString(charDir.resolve("secret.json"),
                "{\"id\":\"c_hero\",\"trueName\":\"Hero\",\"trueIdentity\":\"agent\",\"data\":{},\"beliefs\":[]}");
        Files.writeString(charDir.resolve("relations.jsonl"),
                "{\"observer\":\"c_hero\",\"subject\":\"c_missing\",\"text\":\"x\"}\n");
        IllegalArgumentException relErr = assertThrows(IllegalArgumentException.class,
                () -> ScenarioArchiveService.validateScenario(FS, root, om));
        assertTrue(relErr.getMessage().contains("relations reference unknown character"));
    }

    @Test
    void invalidReferencesInFactsDocsAndArcsRejected(@TempDir Path dir) throws Exception {
        Path root = dir.resolve("scenario");
        writeScenario(root);
        Files.writeString(root.resolve("world/world.json"),
                "{\"regions\":[{\"id\":\"r_test\",\"name\":\"Test Region\"}],"
                        + "\"facts\":[{\"id\":\"f_bad\",\"text\":\"x\",\"lockedUntil\":\"n_missing\"}],"
                        + "\"docs\":{\"regions\":{\"r_missing\":\"missing.md\"}}}");
        IllegalArgumentException refErr = assertThrows(IllegalArgumentException.class,
                () -> ScenarioArchiveService.validateScenario(FS, root, om));
        assertTrue(refErr.getMessage().contains("lockedUntil references unknown node"));
        assertTrue(refErr.getMessage().contains("docs.regions references unknown region"));

        writeScenario(root);
        Files.writeString(root.resolve("arcs/a_main/arc.json"),
                "{\"id\":\"a_main\",\"title\":\"Main\",\"kind\":\"MAIN\",\"nodes\":["
                        + "{\"id\":\"n1\",\"ord\":1,\"scene\":\"Start\",\"options\":[{\"kind\":\"invalid_kind\",\"text\":\"Look\"}]}"
                        + "],\"endings\":[{\"id\":\"e1\",\"text\":\"End\",\"rules\":[{\"unknown\":1}]}],"
                        + "\"threats\":[{\"name\":\"T\",\"steps\":[\"a\",\"b\"],\"hoursPerStep\":2,\"places\":[\"only one\"],\"failOutcome\":\"e1\"}]}");
        IllegalArgumentException arcErr = assertThrows(IllegalArgumentException.class,
                () -> ScenarioArchiveService.validateScenario(FS, root, om));
        assertTrue(arcErr.getMessage().contains("invalid option kind"));
        assertTrue(arcErr.getMessage().contains("unrecognized rule"));
        assertTrue(arcErr.getMessage().contains("places must be empty or have the same length as steps"));
    }

    @Test
    void unknownFieldsAndInvalidStructuredFieldsAreReported(@TempDir Path dir) throws Exception {
        Path root = dir.resolve("scenario");
        writeScenario(root);
        Files.writeString(root.resolve("characters/c_hero/card.json"),
                "{\"id\":\"c_hero\",\"name\":\"Hero\",\"control\":\"PLAYER\",\"rol\":\"typo\"}");
        IllegalArgumentException unknownErr = assertThrows(IllegalArgumentException.class,
                () -> ScenarioArchiveService.validateScenario(FS, root, om));
        assertTrue(unknownErr.getMessage().contains("has unknown field: rol"));

        writeScenario(root);
        Files.delete(root.resolve("characters/c_hero/card.json"));
        Path charDir = root.resolve("characters/c_hero");
        Files.writeString(charDir.resolve("public.json"),
                "{\"id\":\"c_hero\",\"name\":\"Hero\",\"publicName\":\"Hero\",\"kind\":\"INDIVIDUAL\",\"control\":\"PLAYER\",\"data\":{\"role\":\"reporter\"}}");
        Files.writeString(charDir.resolve("secret.json"),
                "{\"id\":\"c_hero\",\"trueName\":\"Hero\",\"trueIdentity\":\"agent\",\"data\":{"
                        + "\"items\":[{\"id\":\"i1\",\"name\":\"X\",\"worldItem\":\"missing_item\"}],"
                        + "\"agenda\":{\"title\":\"a\",\"hoursPerStep\":0,\"steps\":[\"s\"]}},"
                        + "\"beliefs\":[{\"text\":\"b\",\"layer\":\"BAD_LAYER\",\"certainty\":2,\"truthValue\":\"MAYBE\"}]}");
        Files.writeString(charDir.resolve("relations.jsonl"), "");
        IllegalArgumentException fieldErr = assertThrows(IllegalArgumentException.class,
                () -> ScenarioArchiveService.validateScenario(FS, root, om));
        assertTrue(fieldErr.getMessage().contains("worldItem"));
        assertTrue(fieldErr.getMessage().contains("agenda.hoursPerStep"));
        assertTrue(fieldErr.getMessage().contains("invalid beliefs.layer"));
        assertTrue(fieldErr.getMessage().contains("invalid beliefs.truthValue"));
        assertTrue(fieldErr.getMessage().contains("beliefs.certainty"));
    }

    private static void deleteTree(Path path) throws Exception {
        if (!Files.exists(path)) return;
        try (java.util.stream.Stream<Path> walk = Files.walk(path)) {
            walk.sorted(java.util.Comparator.reverseOrder()).forEach(p -> {
                try { Files.deleteIfExists(p); } catch (Exception ignored) { }
            });
        }
    }
}
