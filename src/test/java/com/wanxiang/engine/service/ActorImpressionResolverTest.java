package com.wanxiang.engine.service;

import com.wanxiang.engine.domain.actor.Actor;
import com.wanxiang.engine.domain.shared.ActorKind;
import com.wanxiang.engine.domain.shared.Control;
import com.wanxiang.engine.service.store.ActorStore;
import com.wanxiang.engine.service.read.DefaultActorReader;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ActorImpressionResolverTest {

    @Test
    void prefersStoredImpressionsAndBuildsFallbackFromRelations() {
        ActorStore repo = mock(ActorStore.class);
        Actor observer = Actor.builder().id("c_obs").name("Observer").kind(ActorKind.INDIVIDUAL)
                .control(Control.AI).templates(new ArrayList<>()).data(new HashMap<>()).build();
        Map<String, Object> impressions = new LinkedHashMap<>();
        Map<String, Object> known = new LinkedHashMap<>();
        known.put("knownAs", "公开称呼");
        known.put("attitude", "wary");
        known.put("knowsIdentity", false);
        impressions.put("c_sub", known);
        observer.getData().put("impressions", Map.of("impressions", impressions));
        when(repo.findById("c_obs")).thenReturn(Optional.of(observer));

        ActorImpressionResolver resolver = new ActorImpressionResolver(new DefaultActorReader(repo));
        assertEquals("公开称呼", resolver.impressionFor("c_obs", "c_sub").get("knownAs"));
        assertEquals("公开称呼", resolver.impressionsOf("c_obs").get("c_sub") instanceof Map<?, ?> m ? m.get("knownAs") : null);

        // 旧数据没有 data.impressions 时按 data.relations 现算
        Actor legacy = Actor.builder().id("c_legacy").name("Legacy").kind(ActorKind.INDIVIDUAL)
                .control(Control.AI).templates(new ArrayList<>()).data(new HashMap<>()).build();
        Map<String, Object> rel = new LinkedHashMap<>();
        rel.put("source", "seed");
        rel.put("observer", "c_legacy");
        rel.put("subject", "c_sub");
        rel.put("knownAs", "旧称呼");
        rel.put("knowsIdentity", false);
        rel.put("attitude", "neutral");
        legacy.getData().put("relations", List.of(rel));
        when(repo.findById("c_legacy")).thenReturn(Optional.of(legacy));

        Map<String, Object> built = resolver.impressionFor("c_legacy", "c_sub");
        assertNotNull(built);
        assertEquals("旧称呼", built.get("knownAs"));
        assertTrue(resolver.relationsOf("c_legacy").stream().anyMatch(r -> "c_sub".equals(r.get("subject"))));
    }
}
