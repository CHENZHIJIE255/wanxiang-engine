package com.wanxiang.engine.service;

import com.wanxiang.engine.domain.actor.Actor;
import com.wanxiang.engine.domain.shared.ActorKind;
import com.wanxiang.engine.domain.shared.Control;
import com.wanxiang.engine.service.store.ActorStore;
import com.wanxiang.engine.service.read.ActorView;
import com.wanxiang.engine.service.read.DefaultActorReader;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TurnReadContextTest {

    @Test
    void cachesActorImpressionsAndDisplayNameWithinOneContext() {
        ActorStore repo = mock(ActorStore.class);
        Actor observer = actor("c_obs", "Observer");
        Map<String, Object> impressions = new LinkedHashMap<>();
        Map<String, Object> subjectImp = new LinkedHashMap<>();
        subjectImp.put("knownAs", "公开称呼");
        subjectImp.put("knowsIdentity", false);
        impressions.put("c_sub", subjectImp);
        observer.getData().put("impressions", Map.of("impressions", impressions));
        when(repo.findById("c_obs")).thenReturn(Optional.of(observer));
        Actor subject = actor("c_sub", "真名");
        when(repo.findById("c_sub")).thenReturn(Optional.of(subject));

        ActorImpressionResolver imp = new ActorImpressionResolver(new DefaultActorReader(repo));
        ActorDisplayNameResolver display = new ActorDisplayNameResolver(imp);
        TurnReadContext ctx = new TurnReadContext(new DefaultActorReader(repo), imp, display);

        ActorView observerView = ctx.actor("c_obs");
        assertEquals("c_obs", observerView.id());
        assertEquals("Observer", observerView.name());
        ActorView subjectView = ctx.actor("c_sub");
        assertEquals("公开称呼", ctx.displayNameFor("c_obs", subjectView));
        assertEquals("公开称呼", ctx.displayNameFor("c_obs", subjectView));
        assertTrue(ctx.impressionsOf("c_obs").containsKey("c_sub"));
        verify(repo, times(1)).findById("c_obs");
        verify(repo, times(1)).findById("c_sub");
    }

    private Actor actor(String id, String name) {
        return Actor.builder().id(id).name(name).kind(ActorKind.INDIVIDUAL).control(Control.AI)
                .templates(new ArrayList<>()).data(new HashMap<>()).build();
    }
}
