package com.wanxiang.engine.service.player;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class PlayerCardOverridePathTest {

    @Test
    void resolvesValidCharacterUnderOverrideRoot(@TempDir Path dir) {
        Path root = dir.resolve("overrides");
        Path resolved = PlayerCardOverrideWriter.characterOverrideDir(root, "c_hero_1-2");
        assertEquals(root.resolve("characters").resolve("c_hero_1-2").toAbsolutePath().normalize(), resolved);
        assertTrue(resolved.startsWith(root.resolve("characters").toAbsolutePath().normalize()));
    }

    @Test
    void rejectsTraversalAbsoluteAndInvalidCharacterIds(@TempDir Path dir) {
        Path root = dir.resolve("overrides");
        for (String bad : new String[]{"../../saves", "..", ".", "a/b", "a\\b", "/etc/passwd", "c with space", "", "12345678901234567"}) {
            assertThrows(IllegalArgumentException.class,
                    () -> PlayerCardOverrideWriter.characterOverrideDir(root, bad),
                    "应拒绝非法角色 ID: " + bad);
        }
        assertThrows(IllegalArgumentException.class, () -> PlayerCardOverrideWriter.characterOverrideDir(root, null));
    }
}
