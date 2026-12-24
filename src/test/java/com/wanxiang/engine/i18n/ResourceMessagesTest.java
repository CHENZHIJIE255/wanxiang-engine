package com.wanxiang.engine.i18n;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class ResourceMessagesTest {

    @Test
    void allI18nDomainsHaveAlignedZhAndEnKeys() throws Exception {
        Path root = Path.of("src/main/resources/i18n");
        assertTrue(Files.isDirectory(root));
        List<String> domains;
        try (var stream = Files.list(root)) {
            domains = stream.filter(Files::isDirectory).map(p -> p.getFileName().toString()).sorted().toList();
        }
        assertFalse(domains.isEmpty());
        for (String domain : domains) {
            Set<String> zh = ResourceMessages.keys(domain, "zh-CN");
            Set<String> en = ResourceMessages.keys(domain, "en");
            assertEquals(zh, en, "locale key mismatch in i18n domain: " + domain);
            for (String locale : List.of("zh-CN", "en")) {
                for (Map.Entry<String, String> e : ResourceMessages.all(domain, locale).entrySet()) {
                    assertFalse(e.getValue().isBlank(), "blank i18n value: " + domain + "/" + locale + "/" + e.getKey());
                }
            }
        }
    }

    @Test
    void formatsNamedPlaceholdersAndFailsFastOnMissingKeyOrPlaceholder() {
        String zh = ResourceMessages.format("editor", "zh-CN", "scaffold.region_doc",
                Map.of("name", "港口", "description", "雾港"));
        assertEquals("# 地区：港口\n\n雾港\n", zh);
        String en = ResourceMessages.format("editor", "en", "scaffold.region_doc",
                Map.of("name", "Harbor", "description", "Foggy docks"));
        assertEquals("# Region: Harbor\n\nFoggy docks\n", en);
        assertThrows(IllegalArgumentException.class,
                () -> ResourceMessages.format("editor", "en", "scaffold.region_doc", Map.of("name", "Harbor")));
        assertThrows(IllegalStateException.class,
                () -> ResourceMessages.get("editor", "en", "missing.key"));
    }

    @Test
    void normalizesLocaleAliasesToSupportedResources() {
        assertEquals("en", ResourceMessages.normalizeLocale("en-US"));
        assertEquals("zh-CN", ResourceMessages.normalizeLocale("zh"));
        assertEquals("zh-CN", ResourceMessages.normalizeLocale(null));
        assertEquals("zh-CN", ResourceMessages.normalizeLocale("fr"));
    }
}
