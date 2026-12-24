package com.wanxiang.engine.service.state;

import com.wanxiang.engine.domain.actor.Actor;
import com.wanxiang.engine.domain.shared.ActorKind;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class TransientActorDataTest {

    @Test
    void initializesMarksAndTouchesTransientFields() {
        Actor actor = Actor.builder().id("c_temp").name("Temp").kind(ActorKind.INDIVIDUAL)
                .data(new LinkedHashMap<>()).build();
        TransientActorData data = TransientActorData.of(actor);

        assertFalse(data.transientActor());
        assertEquals("", data.templateId());
        assertEquals(0, data.createdTurn());
        assertEquals(0, data.lastSeenTurn());

        data.initialize("porter", 4, "tpl_temp");
        assertTrue(data.transientActor());
        assertEquals("porter", actor.getData().get("role"));
        assertEquals("tpl_temp", data.templateId());
        assertEquals(4, data.createdTurn());
        assertEquals(4, data.lastSeenTurn());

        data.touchSeen(7);
        assertEquals(4, data.createdTurn(), "touchSeen 不应修改 createdTurn");
        assertEquals(7, data.lastSeenTurn());

        Actor malformed = Actor.builder().id("c_old").name("Old").kind(ActorKind.INDIVIDUAL)
                .data(new LinkedHashMap<>(Map.of("transient", "true", "createdTurn", "2", "lastSeenTurn", 5))).build();
        TransientActorData typed = TransientActorData.of(malformed);
        assertFalse(typed.transientActor(), "只接受布尔 transient");
        assertEquals(0, typed.createdTurn(), "只接受数字 createdTurn");
        assertEquals(5, typed.lastSeenTurn());
    }

    @Test
    void markTransientWorksWithoutInitialDataAndKeepsAliasHelpers() {
        Actor actor = Actor.builder().id("c_t2").name("T2").kind(ActorKind.INDIVIDUAL).build();
        TransientActorData data = TransientActorData.of(actor);
        data.markTransient(3);
        assertTrue(data.transientActor());
        assertEquals(3, data.createdTurn());
        assertEquals(3, data.lastSeenTurn());
        assertTrue(data.addAlias("Short"));
        assertEquals(java.util.List.of("Short"), data.aliases());
    }
}
