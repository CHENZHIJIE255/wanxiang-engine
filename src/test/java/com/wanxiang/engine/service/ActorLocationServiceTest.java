package com.wanxiang.engine.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanxiang.engine.domain.actor.Actor;
import com.wanxiang.engine.domain.shared.ActorKind;
import com.wanxiang.engine.domain.shared.Control;
import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.service.store.ActorStore;
import com.wanxiang.engine.service.read.DefaultActorReader;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ActorLocationServiceTest {

    private final ObjectMapper om = new ObjectMapper();

    private Actor region(String id, String name, String parentId) {
        Map<String, Object> data = new HashMap<>();
        if (parentId != null) data.put("parentId", parentId);
        return Actor.builder().id(id).name(name).kind(ActorKind.REGION).data(data).build();
    }

    private Actor individual(String id, String name, Control control, Map<String, Object> data) {
        return Actor.builder().id(id).name(name).kind(ActorKind.INDIVIDUAL).control(control).data(data).build();
    }

    @Test
    void effectiveRegionUpdateAndContextBlockWork() throws Exception {
        Actor zhejiang = region("r_zj", "浙江", null);
        Actor wenzhou = region("r_wz", "温州", "r_zj");
        Actor lucheng = region("r_lc", "鹿城", "r_wz");
        Actor shanghai = region("r_sh", "上海", null);
        Actor player = individual("c_hero", "Hero", Control.PLAYER, new HashMap<>());
        Actor npc = individual("c_npc", "Npc", Control.AI, new HashMap<>(Map.of(
                "publicInfo", new HashMap<>(Map.of("regionId", "r_lc")),
                "secretInfo", new HashMap<>(Map.of("regionId", "r_wz")),
                "known", true)));
        ActorStore repo = mock(ActorStore.class);
        when(repo.findByKind(ActorKind.REGION)).thenReturn(List.of(zhejiang, wenzhou, lucheng, shanghai));
        when(repo.findByKind(ActorKind.INDIVIDUAL)).thenReturn(List.of(player, npc));
        when(repo.findByName("Npc")).thenReturn(Optional.of(npc));
        ActorLocationService svc = new ActorLocationService(new DefaultActorReader(repo));

        // secretInfo wins as GM truth; publicInfo used in codex
        assertEquals("r_wz", svc.effectiveRegionId(save("r_munich"), npc));
        ActorLocationService withRegions = new ActorLocationService(new DefaultActorReader(repo));
        SaveState st = save("r_lc");
        st.getData().put("location", "浙江·温州·鹿城");
        assertEquals("r_lc", svc.currentPlayerRegionId(st));
        Map<String, Object> codex = withRegions.codexRegion(st, npc);
        assertEquals("r_lc", codex.get("regionId"));
        assertEquals(List.of("浙江", "温州", "鹿城"), codex.get("regionPath"));
        assertTrue(withRegions.codexRegion(st, player).get("regionPath") instanceof List<?> l && l.size() == 3);

        // runtime actor_locations overrides static and validates region id
        svc.applyUpdates(st, om.readTree("{\"Npc\":{\"regionId\":\"r_sh\",\"location\":\"外滩\"}}"));
        assertEquals("r_sh", svc.effectiveRegionId(st, npc));
        String ctx = svc.contextBlock(st);
        assertTrue(ctx.contains("Npc：上海"), ctx);
        assertTrue(ctx.contains("外滩"), ctx);

        // unknown region is ignored
        svc.applyUpdates(st, om.readTree("{\"Npc\":{\"regionId\":\"r_missing\"}}"));
        assertEquals("r_sh", svc.effectiveRegionId(st, npc));

        // 具体位置与主角完全相同才算同地点
        st.getData().put("location", "外滩");
        assertTrue(svc.isAtPlayerLocation(st, "c_npc"));
        assertFalse(svc.isAtPlayerLocation(st, "c_hero"));
        st.getData().put("location", "苏州河");
        assertFalse(svc.isAtPlayerLocation(st, "c_npc"));

        // 同地区允许省略上级前缀（上海·外滩 vs 外滩），跨地区同名地点不匹配
        st.setLocationId("r_sh");
        st.getData().put("location", "上海·外滩");
        assertTrue(svc.isAtPlayerLocation(st, "c_npc"));
        st.setLocationId("r_lc");
        st.getData().put("location", "温州·外滩");
        assertFalse(svc.isAtPlayerLocation(st, "c_npc"));
    }

    private SaveState save(String locationId) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("activeArc", "a1");
        data.put("turnNo", 0);
        return SaveState.builder().slot("slot1").day(1).hour(8).minute(0)
                .locationId(locationId).playerId("c_hero").data(data).build();
    }
}
