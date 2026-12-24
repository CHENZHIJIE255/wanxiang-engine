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
    void readsAndWritesCurrentSlotMetaAndIgnoresLegacyMetaJson(@TempDir Path dir) throws Exception {
        Path legacyDir = dir.resolve("legacy");
        Files.createDirectories(legacyDir);
        Files.writeString(legacyDir.resolve("meta.json"), "{\"turnNo\":3,\"day\":2,\"hour\":4,\"minute\":5}");
        assertNull(store.readSlotMeta(legacyDir, "slot1"), "只有旧 meta.json 的槽位不再识别");

        Path slotDir = dir.resolve("slot");
        Files.createDirectories(slotDir);
        Files.writeString(slotDir.resolve("slot.json"),
                "{\"formatVersion\":1,\"id\":\"slot2\",\"name\":\"Old\"}");
        Map<String, Object> fromSlot = store.readSlotMeta(slotDir, "slot2");
        assertNotNull(fromSlot);
        assertEquals(SaveSlotStore.CURRENT_FORMAT_VERSION, fromSlot.get("formatVersion"));
        assertEquals("Old", fromSlot.get("name"));

        Files.writeString(slotDir.resolve("slot.json"), "{\"id\":\"slot2\",\"name\":\"NoVersion\"}");
        assertThrows(IllegalArgumentException.class, () -> store.readSlotMeta(slotDir, "slot2"));

        Map<String, Object> written = Map.of("id", "slot3", "name", "New", "turnNo", 1);
        store.writeSlotMeta(slotDir, written);
        Map<String, Object> read = store.readSlotMeta(slotDir, "slot3");
        assertEquals(SaveSlotStore.CURRENT_FORMAT_VERSION, read.get("formatVersion"));
        assertEquals(1, read.get("turnNo"));
    }

    @Test
    void rejectsLegacyAndFutureSlotFormatVersions(@TempDir Path dir) throws Exception {
        Path slotDir = dir.resolve("future");
        Files.createDirectories(slotDir);
        Files.writeString(slotDir.resolve("slot.json"),
                "{\"formatVersion\":0,\"id\":\"slot1\"}");
        assertThrows(IllegalArgumentException.class, () -> store.readSlotMeta(slotDir, "slot1"));

        Files.writeString(slotDir.resolve("slot.json"),
                "{\"formatVersion\":" + (SaveSlotStore.CURRENT_FORMAT_VERSION + 1) + ",\"id\":\"slot1\"}");
        assertThrows(IllegalArgumentException.class, () -> store.readSlotMeta(slotDir, "slot1"));
    }
}
