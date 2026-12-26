package com.wanxiang.engine.service;

import com.wanxiang.engine.domain.actor.Actor;
import com.wanxiang.engine.service.prompt.PromptLabels;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;

class ActorDisplayNameResolverTest {

    private final ActorDisplayNameResolver resolver =
            new ActorDisplayNameResolver(mock(ActorImpressionResolver.class));

    private static Actor actor(String name, Map<String, Object> extra) {
        Map<String, Object> data = new LinkedHashMap<>(extra);
        return Actor.builder().id("c_test").name(name).control(com.wanxiang.engine.domain.shared.Control.AI)
                .data(data).build();
    }

    @Test
    void unresolvedHiddenActorNeverFallsBackToTrueName() {
        Actor withRole = actor("赤鸦", Map.of("known", false, "role", "北方口音的外乡女人"));
        assertEquals("北方口音的外乡女人", resolver.resolve("c_obs", withRole, Map.of()));

        Actor withoutRole = actor("赤鸦", Map.of("known", false));
        assertEquals(PromptLabels.get("fact_validator.009"), resolver.resolve("c_obs", withoutRole, Map.of()));
    }

    @Test
    void publicAliasKnownIdentityAndKnownActorStillResolveNormally() {
        Actor withAlias = actor("赤鸦", Map.of("known", false, "publicName", "红围巾女人"));
        assertEquals("红围巾女人", resolver.resolve("c_obs", withAlias, Map.of()));

        Actor known = actor("线人", Map.of("known", true));
        assertEquals("线人", resolver.resolve("c_obs", known, Map.of()));

        assertEquals("赤鸦", resolver.resolve("c_obs", withAlias, Map.of("knowsIdentity", true)));
        assertEquals("红围巾", resolver.resolve("c_obs", withAlias, Map.of("knownAs", "红围巾")));
    }
}
