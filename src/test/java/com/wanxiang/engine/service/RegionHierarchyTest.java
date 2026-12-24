package com.wanxiang.engine.service;

import com.wanxiang.engine.domain.actor.Actor;
import com.wanxiang.engine.domain.shared.ActorKind;
import com.wanxiang.engine.domain.state.SaveState;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class RegionHierarchyTest {

    private Actor region(String id, String name, String parentId) {
        Map<String, Object> data = new LinkedHashMap<>();
        if (parentId != null) data.put("parentId", parentId);
        return Actor.builder().id(id).name(name).kind(ActorKind.REGION).data(data).build();
    }

    @Test
    void resolvesDeepestRegionForOverlappingHierarchicalNames() {
        Actor germany = region("r_de", "德国", null);
        Actor berlin = region("r_berlin", "柏林", "r_de");
        Actor mitte = region("r_mitte", "米特区", "r_berlin");
        Actor munich = region("r_munich", "慕尼黑", "r_de");
        List<Actor> regions = List.of(germany, berlin, mitte, munich);
        Map<String, Actor> byId = RegionHierarchy.byId(regions);

        assertEquals("r_berlin", RegionHierarchy.resolveBest(regions, "德国·柏林", null).getId());
        assertEquals("r_mitte", RegionHierarchy.resolveBest(regions, "德国·柏林·米特区", null).getId());
        assertEquals("r_munich", RegionHierarchy.resolveBest(regions, "慕尼黑", null).getId());
        assertEquals("r_de", RegionHierarchy.resolveBest(regions, "r_de", null).getId());
        assertEquals("r_berlin", RegionHierarchy.resolveBest(regions, "", "r_berlin").getId());

        assertEquals(2, RegionHierarchy.depth(mitte, byId));
        assertEquals(1, RegionHierarchy.depth(berlin, byId));
        assertEquals(List.of("r_de", "r_berlin", "r_mitte"),
                RegionHierarchy.lineageRootToLeaf(mitte, byId).stream().map(Actor::getId).toList());
        assertEquals("德国 › 柏林 › 米特区", RegionHierarchy.lineagePathLabel(mitte, byId));
        assertEquals("", RegionHierarchy.lineagePathLabel(germany, byId));
    }

    @Test
    void locationMatchesChildAndAncestorsAndGuardsCycles() {
        Actor germany = region("r_de", "德国", null);
        Actor berlin = region("r_berlin", "柏林", "r_de");
        Actor mitte = region("r_mitte", "米特区", "r_berlin");
        List<Actor> regions = List.of(germany, berlin, mitte);
        SaveState st = SaveState.builder().slot("slot1").locationId("r_mitte").data(new LinkedHashMap<>()).build();
        st.getData().put("location", "德国·柏林·米特区");

        assertTrue(RegionHierarchy.locationMatches(st, "米特区", regions));
        assertTrue(RegionHierarchy.locationMatches(st, "柏林", regions));
        assertTrue(RegionHierarchy.locationMatches(st, "德国", regions));
        assertTrue(RegionHierarchy.locationMatches(st, "r_berlin", regions));
        assertFalse(RegionHierarchy.locationMatches(st, "慕尼黑", regions));

        // 成环时链路计算不能死循环
        Actor a = region("r_a", "A", "r_b");
        Actor b = region("r_b", "B", "r_a");
        assertEquals(2, RegionHierarchy.lineageRootToLeaf(a, RegionHierarchy.byId(List.of(a, b))).size());
    }
}
