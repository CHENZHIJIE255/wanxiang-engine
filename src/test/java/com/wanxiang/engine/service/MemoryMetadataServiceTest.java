package com.wanxiang.engine.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanxiang.engine.service.store.ActorStore;
import com.wanxiang.engine.service.read.DefaultActorReader;
import com.wanxiang.engine.domain.actor.Actor;
import com.wanxiang.engine.domain.shared.ActorKind;
import com.wanxiang.engine.domain.shared.Control;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class MemoryMetadataServiceTest {

    private final ObjectMapper om = new ObjectMapper();
    private final ActorStore repo = mock(ActorStore.class);
    private final MemoryMetadataService service = new MemoryMetadataService(new DefaultActorReader(repo), new ActorMentionResolver());

    @Test
    void resolvesExplicitSubjectsAndMatchesAliasesCaseInsensitively() throws Exception {
        Actor owner = actor("c_owner", "Owner");
        Actor alice = actor("c_alice", "Alice");
        alice.getData().put("publicInfo", new HashMap<>(Map.of(
                "publicName", "Red Scarf",
                "aliases", List.of("Scarlet"))));
        Actor bob = actor("c_bob", "Bob");
        Actor single = actor("c_lin", "林");
        when(repo.findByKind(ActorKind.INDIVIDUAL)).thenReturn(List.of(alice, bob, single));
        when(repo.findByName("Bob")).thenReturn(Optional.of(bob));
        when(repo.findById("c_bob")).thenReturn(Optional.of(bob));

        var noteNode = om.readTree("{\"subjects\":[\"Bob\",\"missing\"],\"keywords\":[\"K1\",\"k2\"]}");
        String subjectIds = service.subjectIds(owner.getId(), "ALICE met RED SCARF; 树林里没有人", noteNode);

        List<String> ids = MemoryMetadataService.parseSubjectIds(subjectIds);
        assertTrue(ids.contains("c_bob"), "显式 subject 应解析为角色 id");
        assertTrue(ids.contains("c_alice"), "应匹配大小写不敏感的名字/publicInfo 公开名");
        assertFalse(ids.contains("c_lin"), "单字名称不应误命中");
        assertEquals(",c_bob,c_alice,", subjectIds);
        assertTrue(service.keywords("ignored", noteNode).contains("k1"));
        assertEquals("note", service.kind(om.readTree("{\"kind\":\"note\"}"), "event"));
    }

    @Test
    void matchesPublicInfoAliasesAndCapsSubjectsAndKeywords() {
        Actor owner = actor("c_owner", "Owner");
        List<Actor> actors = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            String name = "角色" + (char) ('甲' + i);
            Actor a = actor("c_a" + i, name);
            if (i == 0) a.getData().put("publicInfo", new HashMap<>(Map.of("aliases", List.of("披风客"))));
            actors.add(a);
        }
        when(repo.findByKind(ActorKind.INDIVIDUAL)).thenReturn(actors);
        String text = "披风客 " + String.join(" ", actors.stream().map(Actor::getName).toList());
        List<String> ids = MemoryMetadataService.parseSubjectIds(service.subjectIds(owner.getId(), text, null));
        assertTrue(ids.contains("c_a0"), "应读取 publicInfo.aliases");
        assertEquals(8, ids.size(), "subjectIds 最多 8 个");

        StringBuilder many = new StringBuilder("{\"keywords\":[");
        for (int i = 0; i < 30; i++) {
            if (i > 0) many.append(',');
            many.append("\"kw").append(i).append('\"');
        }
        many.append("]}");
        var noteNode = assertDoesNotThrow(() -> om.readTree(many.toString()));
        String keywords = service.keywords("ignored", noteNode);
        assertFalse(keywords.isBlank());
        assertTrue(keywords.split(",").length <= 24, "keywords 最多 24 个");
    }

    @Test
    void chineseBigramsSkipCommonStopWordsAndParseSubjectIds() {
        String keywords = service.keywords("我的了解与行动", null);
        assertTrue(keywords.contains("了解"));
        assertFalse(keywords.contains("的了"), "中文二元组关键词应过滤常见停用词");
        assertEquals("", service.subjectIds("c_owner", "", null));
        assertEquals(List.of("c_a", "c_b"), MemoryMetadataService.parseSubjectIds(",c_a,c_b,"));
        assertEquals(",c_a,", MemoryMetadataService.subjectToken("c_a"));
    }

    private Actor actor(String id, String name) {
        return Actor.builder().id(id).name(name).kind(ActorKind.INDIVIDUAL).control(Control.AI)
                .templates(new ArrayList<>()).data(new HashMap<>()).build();
    }
}
