package com.wanxiang.engine.architecture;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 模块边界静态守卫：防止 JPA/适配器/文件系统细节重新泄漏进业务服务、Web 层或领域模型。 */
class ModuleBoundaryTest {

    private static final Path SOURCE_ROOT = Path.of("src/main/java");
    private static final Set<String> FILE_IO_ADAPTERS = Set.of(
            "com/wanxiang/engine/service/store/LocalFileStore.java",
            "com/wanxiang/engine/service/FileSaveSlotStore.java",
            "com/wanxiang/engine/service/scenario/FileScenarioPackageStore.java"
    );

    @Test
    void serviceAndWebDoNotDependOnJpaRepositoriesOrPersistenceAdapters() throws IOException {
        assertNoImportsInDir("com/wanxiang/engine/service",
                "com.wanxiang.engine.repo.", "com.wanxiang.engine.adapter.", "jakarta.persistence.");
        assertNoImportsInDir("com/wanxiang/engine/web",
                "com.wanxiang.engine.repo.", "com.wanxiang.engine.adapter.", "jakarta.persistence.");
    }

    @Test
    void domainDoesNotDependOnPersistenceJacksonOrSpring() throws IOException {
        assertNoImportsInDir("com/wanxiang/engine/domain",
                "jakarta.persistence.", "org.springframework.", "com.fasterxml.jackson.",
                "com.wanxiang.engine.repo.", "com.wanxiang.engine.adapter.", "com.wanxiang.engine.service.");
    }

    @Test
    void adapterDoesNotDependOnWeb() throws IOException {
        assertNoImportsInDir("com/wanxiang/engine/adapter", "com.wanxiang.engine.web.");
    }

    @Test
    void legacyEntityPackageIsRemovedAndNeverImported() throws IOException {
        assertFalse(Files.exists(SOURCE_ROOT.resolve("com/wanxiang/engine/entity")),
                "legacy com.wanxiang.engine.entity package must not exist (JPA entities belong under adapter.persistence.entity)");
        List<String> violations = new ArrayList<>();
        for (Path file : allMainJavaFiles()) {
            List<String> lines = Files.readAllLines(file);
            for (int i = 0; i < lines.size(); i++) {
                if (lines.get(i).contains("com.wanxiang.engine.entity")) {
                    violations.add(SOURCE_ROOT.relativize(file) + ":" + (i + 1) + " " + lines.get(i).trim());
                }
            }
        }
        assertTrue(violations.isEmpty(), "legacy entity package references:\n" + String.join("\n", violations));
    }

    @Test
    void jpaAnnotationsOnlyLiveUnderPersistenceAdapter() throws IOException {
        List<String> violations = new ArrayList<>();
        Path allowedDir = SOURCE_ROOT.resolve("com/wanxiang/engine/adapter/persistence");
        for (Path file : allMainJavaFiles()) {
            if (file.startsWith(allowedDir)) continue;
            List<String> lines = Files.readAllLines(file);
            for (int i = 0; i < lines.size(); i++) {
                if (lines.get(i).contains("jakarta.persistence")) {
                    violations.add(SOURCE_ROOT.relativize(file) + ":" + (i + 1) + " " + lines.get(i).trim());
                }
            }
        }
        assertTrue(violations.isEmpty(), "JPA code outside adapter.persistence:\n" + String.join("\n", violations));
    }

    @Test
    void adapterEntitiesOnlyReferencedByPersistenceAdaptersAndRepositories() throws IOException {
        List<String> violations = new ArrayList<>();
        Path adapterDir = SOURCE_ROOT.resolve("com/wanxiang/engine/adapter");
        Path repoDir = SOURCE_ROOT.resolve("com/wanxiang/engine/repo");
        for (Path file : allMainJavaFiles()) {
            if (file.startsWith(adapterDir) || file.startsWith(repoDir)) continue;
            List<String> lines = Files.readAllLines(file);
            for (int i = 0; i < lines.size(); i++) {
                if (lines.get(i).contains("com.wanxiang.engine.adapter.persistence.entity")) {
                    violations.add(SOURCE_ROOT.relativize(file) + ":" + (i + 1) + " " + lines.get(i).trim());
                }
            }
        }
        assertTrue(violations.isEmpty(), "adapter entity references outside persistence/repo:\n" + String.join("\n", violations));
    }

    @Test
    void storePortsDoNotExposePersistenceEntities() throws IOException {
        List<String> violations = new ArrayList<>();
        Path storeDir = SOURCE_ROOT.resolve("com/wanxiang/engine/service/store");
        for (Path file : Files.walk(storeDir).filter(p -> p.toString().endsWith(".java")).toList()) {
            List<String> lines = Files.readAllLines(file);
            for (int i = 0; i < lines.size(); i++) {
                String line = lines.get(i);
                if (line.contains("adapter.persistence.entity") || line.contains("com.wanxiang.engine.entity")) {
                    violations.add(SOURCE_ROOT.relativize(file) + ":" + (i + 1) + " " + line.trim());
                }
            }
        }
        assertTrue(violations.isEmpty(), "store ports leak persistence entities:\n" + String.join("\n", violations));
    }

    @Test
    void fileIoIsOnlyUsedInsideDedicatedFileStoreAdapters() throws IOException {
        List<String> violations = new ArrayList<>();
        for (Path file : allMainJavaFiles()) {
            String rel = SOURCE_ROOT.relativize(file).toString().replace('\\', '/');
            if (FILE_IO_ADAPTERS.contains(rel)) continue;
            List<String> lines = Files.readAllLines(file);
            for (int i = 0; i < lines.size(); i++) {
                String line = lines.get(i).trim();
                if (line.equals("import java.nio.file.Files;") || line.equals("import java.nio.file.Paths;")
                        || line.equals("import static java.nio.file.Files.*;")
                        || line.equals("import static java.nio.file.Paths.*;")) {
                    violations.add(rel + ":" + (i + 1) + " " + line);
                }
            }
        }
        assertTrue(violations.isEmpty(), "direct java.nio.file.Files/Paths usage outside file store adapters:\n"
                + String.join("\n", violations));
    }

    @Test
    void playerCardDocumentRendererStaysFreeOfStorageAndStateAccess() throws IOException {
        Path file = SOURCE_ROOT.resolve("com/wanxiang/engine/service/player/PlayerCardDocumentRenderer.java");
        assertTrue(Files.isRegularFile(file), "missing PlayerCardDocumentRenderer");
        List<String> violations = new ArrayList<>();
        List<String> lines = Files.readAllLines(file);
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i).trim();
            if (!line.startsWith("import ")) continue;
            for (String forbidden : List.of(
                    "com.wanxiang.engine.service.store.",
                    "com.wanxiang.engine.repo.",
                    "com.wanxiang.engine.adapter.",
                    "com.wanxiang.engine.service.read.",
                    "com.wanxiang.engine.service.state.",
                    "java.nio.file.")) {
                if (line.startsWith("import " + forbidden)) {
                    violations.add(SOURCE_ROOT.relativize(file) + ":" + (i + 1) + " " + line);
                }
            }
        }
        assertTrue(violations.isEmpty(), "PlayerCardDocumentRenderer must stay a pure renderer (no I/O/storage/raw state):\n"
                + String.join("\n", violations));
    }

    private List<Path> allMainJavaFiles() throws IOException {
        try (Stream<Path> files = Files.walk(SOURCE_ROOT)) {
            return files.filter(p -> p.toString().endsWith(".java")).toList();
        }
    }

    private void assertNoImportsInDir(String relativeDir, String... forbiddenPrefixes) throws IOException {
        Path dir = SOURCE_ROOT.resolve(relativeDir);
        assertTrue(Files.isDirectory(dir), "missing source directory " + dir);
        List<String> violations = new ArrayList<>();
        try (Stream<Path> files = Files.walk(dir)) {
            for (Path file : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                List<String> lines = Files.readAllLines(file);
                for (int i = 0; i < lines.size(); i++) {
                    String line = lines.get(i).trim();
                    if (!line.startsWith("import ")) continue;
                    for (String prefix : forbiddenPrefixes) {
                        if (line.startsWith("import " + prefix) || line.startsWith("import static " + prefix)) {
                            violations.add(SOURCE_ROOT.relativize(file) + ":" + (i + 1) + " " + line);
                        }
                    }
                }
            }
        }
        assertTrue(violations.isEmpty(), "forbidden module dependencies:\n" + String.join("\n", violations));
    }
}
