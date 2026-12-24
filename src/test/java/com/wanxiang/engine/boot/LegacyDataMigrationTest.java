package com.wanxiang.engine.boot;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.env.MockEnvironment;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class LegacyDataMigrationTest {

    @Test
    void copiesLegacyDbAndTraceOnlyWhenTargetMissing(@TempDir Path dir) throws Exception {
        Path legacy = dir.resolve("lingdi.mv.db");
        Path legacyTrace = dir.resolve("lingdi.trace.db");
        Files.writeString(legacy, "legacy-db");
        Files.writeString(legacyTrace, "legacy-trace");
        Path base = dir.resolve("wanxiang");

        Path migrated = LegacyDataMigration.migrateIfNeeded(base);
        assertEquals(dir.resolve("wanxiang.mv.db"), migrated);
        assertEquals("legacy-db", Files.readString(dir.resolve("wanxiang.mv.db")));
        assertEquals("legacy-trace", Files.readString(dir.resolve("wanxiang.trace.db")));
        assertTrue(Files.exists(legacy), "legacy file is kept as backup");

        Files.writeString(dir.resolve("wanxiang.mv.db"), "new-db");
        assertNull(LegacyDataMigration.migrateIfNeeded(base), "existing new DB must never be overwritten");
        assertEquals("new-db", Files.readString(dir.resolve("wanxiang.mv.db")));
    }

    @Test
    void ignoresNonDefaultDatabaseNameOrH2MemoryUrl(@TempDir Path dir) throws Exception {
        Files.writeString(dir.resolve("lingdi.mv.db"), "legacy");
        assertNull(LegacyDataMigration.migrateIfNeeded(dir.resolve("custom")));
        assertNull(LegacyDataMigrationEnvironmentPostProcessor.h2FilePath("jdbc:h2:mem:test;DB_CLOSE_DELAY=-1"));
        assertEquals(dir.resolve("wanxiang").toAbsolutePath().normalize(),
                LegacyDataMigrationEnvironmentPostProcessor.h2FilePath("jdbc:h2:file:" + dir.resolve("wanxiang") + ";AUTO_SERVER=TRUE"));
    }

    @Test
    void environmentPostProcessorMigratesLegacyDbBeforeDataSourceStartup(@TempDir Path dir) throws Exception {
        Files.writeString(dir.resolve("lingdi.mv.db"), "legacy-db");
        MockEnvironment env = new MockEnvironment()
                .withProperty("spring.datasource.url", "jdbc:h2:file:" + dir.resolve("wanxiang") + ";AUTO_SERVER=TRUE")
                .withProperty("wanxiang.migrate-legacy-data", "true");
        new LegacyDataMigrationEnvironmentPostProcessor().postProcessEnvironment(env, null);
        assertTrue(Files.isRegularFile(dir.resolve("wanxiang.mv.db")));
        assertEquals("legacy-db", Files.readString(dir.resolve("wanxiang.mv.db")));
    }

    @Test
    void environmentPostProcessorCanBeDisabled(@TempDir Path dir) throws Exception {
        Files.writeString(dir.resolve("lingdi.mv.db"), "legacy-db");
        MockEnvironment env = new MockEnvironment()
                .withProperty("spring.datasource.url", "jdbc:h2:file:" + dir.resolve("wanxiang"))
                .withProperty("wanxiang.migrate-legacy-data", "false");
        new LegacyDataMigrationEnvironmentPostProcessor().postProcessEnvironment(env, null);
        assertFalse(Files.exists(dir.resolve("wanxiang.mv.db")));
    }
}
