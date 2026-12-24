package com.wanxiang.engine.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanxiang.engine.service.character.CharacterDataSupport;
import com.wanxiang.engine.service.store.LocalFileStore;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class CharacterDataSupportTest {

    private final ObjectMapper om = new ObjectMapper();

    @Test
    void parseRelationsIgnoresBlankCommentsAndBrokenLines() {
        String text = """
                # comment
                {"observer":"a","subject":"b","topic":"about_other","text":"first"}

                not json
                {"observer":"a","subject":"c","topic":"attitude","to":"wary","how":"he lied"}
                """;
        List<Map<String, Object>> rels = CharacterDataSupport.parseRelations(om, text);
        assertEquals(2, rels.size());
        assertEquals("b", rels.get(0).get("subject"));
        assertEquals("c", rels.get(1).get("subject"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void buildImpressionsFoldsAttitudesAndKeepsKeyEventsForReconciliation() {
        List<Map<String, Object>> rels = List.of(
                Map.of("observer", "me", "subject", "ally", "topic", "about_other",
                        "knownAs", "Ally", "knowsIdentity", true, "attitude", "trusted",
                        "text", "old partner"),
                Map.of("observer", "me", "subject", "ally", "topic", "conflict", "from", "trusted", "to", "wary",
                        "how", "I left my post without telling him", "sourceEventId", "e_041", "keyEvent", true),
                Map.of("observer", "me", "subject", "ally", "topic", "reconcile", "from", "wary", "to", "trusted",
                        "how", "I admitted my mistake and he covered for me", "sourceEventId", "e_072",
                        "importance", 0.9, "confidence", "known"),
                Map.of("observer", "me", "subject", "ally", "topic", "learned_secret", "secretId", "sec_x",
                        "how", "he told me the truth", "sourceEventId", "e_080"),
                Map.of("observer", "me", "subject", "ally", "topic", "other_knows_me", "secretId", "sec_mine",
                        "how", "he saw my badge", "confidence", "known")
        );
        Map<String, Object> out = CharacterDataSupport.buildImpressions("me", rels, 8);
        assertEquals(true, out.get("_generated"));
        Map<String, Object> imps = (Map<String, Object>) out.get("impressions");
        Map<String, Object> ally = (Map<String, Object>) imps.get("ally");
        assertEquals("Ally", ally.get("knownAs"));
        assertEquals(true, ally.get("knowsIdentity"));
        assertEquals("trusted", ally.get("attitude")); // reconcile 的 to 覆盖 conflict 的 wary
        assertEquals("he told me the truth", ally.get("summary"));
        assertEquals("e_080", ally.get("lastEventId"));
        assertTrue(((List<String>) ally.get("knowsSecretIds")).contains("sec_x"));
        assertTrue(((List<String>) ally.get("othersKnowMySecretIds")).contains("sec_mine"));
        List<Map<String, Object>> keys = (List<Map<String, Object>>) ally.get("keyEvents");
        assertEquals(2, keys.size());
        assertEquals("conflict", keys.get(0).get("type"));
        assertEquals("e_041", keys.get(0).get("eventId"));
        assertEquals("reconcile", keys.get(1).get("type"));
        assertEquals("e_072", keys.get(1).get("eventId"));
        assertTrue(String.valueOf(keys.get(1).get("how")).contains("admitted my mistake"));
    }

    @Test
    void writeImpressionsWritesReadableJson() throws Exception {
        Path dir = Files.createTempDirectory("wanxiang-impressions-");
        try {
            Map<String, Object> view = CharacterDataSupport.buildImpressions("me", List.of(), 0);
            CharacterDataSupport.writeImpressions(new LocalFileStore(), om, dir, view);
            String text = Files.readString(dir.resolve("impressions.json"));
            assertTrue(text.contains("\"_generated\""));
            assertTrue(text.contains("\"observer\""));
            assertTrue(text.contains("\"impressions\""));
        } finally {
            try (var walk = Files.walk(dir)) {
                walk.sorted(java.util.Comparator.reverseOrder()).forEach(p -> {
                    try { Files.deleteIfExists(p); } catch (Exception ignored) { }
                });
            }
        }
    }
}
