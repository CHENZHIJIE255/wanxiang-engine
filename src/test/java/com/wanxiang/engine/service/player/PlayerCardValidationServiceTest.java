package com.wanxiang.engine.service.player;

import com.wanxiang.engine.domain.actor.Actor;
import com.wanxiang.engine.domain.shared.ActorKind;
import com.wanxiang.engine.domain.shared.Control;
import com.wanxiang.engine.service.store.ActorStore;
import com.wanxiang.engine.service.read.ActorReader;
import com.wanxiang.engine.service.read.DefaultActorReader;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class PlayerCardValidationServiceTest {

    @Test
    void relationSeedStoresCanonicalSubjectIdWhenInputUsesAlias() {
        ActorStore repo = mock(ActorStore.class);
        Actor target = Actor.builder().id("c_target").kind(ActorKind.INDIVIDUAL).control(Control.AI)
                .name("Target").templates(new ArrayList<>())
                .data(new LinkedHashMap<>(Map.of("aliases", List.of("Alias")))).build();
        when(repo.findAll()).thenReturn(List.of(target));
        ActorReader reader = new DefaultActorReader(repo);
        PlayerCardValidationService service = new PlayerCardValidationService(reader, null);

        List<Map<String, Object>> rows = service.parseRelationSeeds(
                Map.of("relations", List.of(Map.of("subject", "Alias", "attitude", "wary"))), "c_custom");

        assertEquals(1, rows.size());
        assertEquals("c_target", rows.get(0).get("subject"));
    }
}
