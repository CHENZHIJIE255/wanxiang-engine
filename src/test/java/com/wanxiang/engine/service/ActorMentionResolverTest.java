package com.wanxiang.engine.service;

import com.wanxiang.engine.domain.actor.Actor;
import com.wanxiang.engine.domain.shared.ActorKind;
import com.wanxiang.engine.domain.shared.Control;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ActorMentionResolverTest {

    private final ActorMentionResolver resolver = new ActorMentionResolver();

    @Test
    void matchesAliasesCaseInsensitivelyByInputPositionAndSkipsSingleCharNames() {
        Actor alice = actor("c_alice", "Alice");
        alice.getData().put("publicInfo", new java.util.HashMap<>(Map.of(
                "publicName", "Red Scarf",
                "aliases", List.of("Scarlet"))));
        Actor bob = actor("c_bob", "Bob");
        Actor single = actor("c_lin", "林");

        List<Actor> found = resolver.mentionedActors("bob met RED SCARF；树林里没有人", List.of(alice, bob, single));
        assertEquals(List.of(bob, alice), found, "按输入中首次出现位置排序，大小写不敏感并读取 publicInfo");
        assertEquals(alice, resolver.firstMentioned("bob met RED SCARF", List.of(alice, bob), "c_bob"));
        assertNull(resolver.firstMentioned("树林里没有人", List.of(single), "c_other"));
        assertTrue(ActorMentionResolver.knownNames(alice).contains("red scarf"));
        assertTrue(ActorMentionResolver.knownNames(alice).contains("scarlet"));
    }

    private Actor actor(String id, String name) {
        return Actor.builder().id(id).name(name).kind(ActorKind.INDIVIDUAL).control(Control.AI)
                .templates(new ArrayList<>()).data(new HashMap<>()).build();
    }
}
