package com.wanxiang.engine.service.store;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class LocalFileStoreTest {

    @Test
    void supportsAtomicWriteAppendCopyMoveWalkAndDelete(@TempDir Path dir) throws Exception {
        LocalFileStore store = new LocalFileStore();
        Path file = dir.resolve("nested/file.txt");

        store.writeStringAtomic(file, "hello");
        assertEquals("hello", store.readString(file));
        store.appendString(file, " world");
        assertEquals("hello world", store.readString(file));
        assertTrue(store.size(file) > 0);
        assertNotNull(store.lastModified(file));

        Path copy = dir.resolve("nested/copy.txt");
        store.copy(file, copy, false);
        assertEquals("hello world", Files.readString(copy));
        Path moved = dir.resolve("moved.txt");
        store.move(copy, moved, true, true);
        assertFalse(store.exists(copy));
        assertTrue(store.exists(moved));

        Path nested = dir.resolve("nested");
        List<Path> children = store.list(nested);
        assertTrue(children.stream().anyMatch(p -> p.getFileName().toString().equals("file.txt")));
        assertTrue(store.walk(nested).stream().anyMatch(p -> p.getFileName().toString().equals("file.txt")));

        store.deleteTree(nested);
        assertFalse(store.exists(nested));
        assertTrue(store.list(dir.resolve("missing")).isEmpty());
        store.deleteIfExists(file);
        assertFalse(store.exists(file));
    }
}
