package com.wanxiang.engine.architecture;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** 模块边界静态守卫：防止 JPA/适配器细节重新泄漏进业务服务、Web 层或领域模型。 */
class ModuleBoundaryTest {

    private static final Path SOURCE_ROOT = Path.of("src/main/java");

    @Test
    void serviceAndWebDoNotDependOnJpaRepositoriesOrPersistenceAdapters() throws IOException {
        assertNoImports("com/wanxiang/engine/service",
                "com.wanxiang.engine.repo.", "com.wanxiang.engine.adapter.", "jakarta.persistence.");
        assertNoImports("com/wanxiang/engine/web",
                "com.wanxiang.engine.repo.", "com.wanxiang.engine.adapter.", "jakarta.persistence.");
    }

    @Test
    void domainDoesNotDependOnPersistenceOrSpring() throws IOException {
        assertNoImports("com/wanxiang/engine/domain",
                "jakarta.persistence.", "org.springframework.", "com.wanxiang.engine.repo.",
                "com.wanxiang.engine.adapter.", "com.wanxiang.engine.service.");
    }

    @Test
    void adapterDoesNotDependOnWeb() throws IOException {
        assertNoImports("com/wanxiang/engine/adapter", "com.wanxiang.engine.web.");
    }

    private void assertNoImports(String relativeDir, String... forbiddenPrefixes) throws IOException {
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
