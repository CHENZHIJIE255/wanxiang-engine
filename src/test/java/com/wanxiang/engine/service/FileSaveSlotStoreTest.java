package com.wanxiang.engine.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class FileSaveSlotStoreTest {

    private final ObjectMapper om = new ObjectMapper();
    private final FileSaveSlotStore store = new FileSaveSlotStore(om);

    @Test
    void migratesLegacySlotMetaAndWritesCurrentVersion(@TempDir Path dir) throws Exception {
        Path legacyDir = dir.resolve("legacy");
        Files.createDirectories(legacyDir);
        Files.writeString(legacyDir.resolve("meta.json"), "{\"turnNo\":3,\"day\":2,\"hour\":4,\"minute\":5}");
        Map<String, Object> migrated = store.readSlotMeta(legacyDir, "slot1");
        assertNotNull(migrated);
        assertEquals(SaveSlotStore.CURRENT_FORMAT_VERSION, migrated.get("formatVersion"));
        assertEquals(3, migrated.get("turnNo"));

        Path slotDir = dir.resolve("slot");
        Files.createDirectories(slotDir);
        Files.writeString(slotDir.resolve("slot.json"), "{\"id\":\"slot2\",\"name\":\"Old\"}");
        Map<String, Object> fromSlot = store.readSlotMeta(slotDir, "slot2");
        assertEquals(SaveSlotStore.CURRENT_FORMAT_VERSION, fromSlot.get("formatVersion"));
        assertEquals("Old", fromSlot.get("name"));

        Map<String, Object> written = Map.of("id", "slot3", "name", "New", "turnNo", 1);
        store.writeSlotMeta(slotDir, written);
        Map<String, Object> read = store.readSlotMeta(slotDir, "slot3");
        assertEquals(SaveSlotStore.CURRENT_FORMAT_VERSION, read.get("formatVersion"));
        assertEquals(1, read.get("turnNo"));
    }

    @Test
    void rejectsFutureSlotFormatVersion(@TempDir Path dir) throws Exception {
        Path slotDir = dir.resolve("future");
        Files.createDirectories(slotDir);
        Files.writeString(slotDir.resolve("slot.json"),
                "{\"formatVersion\":" + (SaveSlotStore.CURRENT_FORMAT_VERSION + 1) + ",\"id\":\"slot1\"}");
        assertThrows(IllegalArgumentException.class, () -> store.readSlotMeta(slotDir, "slot1"));
    }
}
