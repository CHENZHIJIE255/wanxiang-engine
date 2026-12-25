package com.wanxiang.engine.scenario;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class WorldAnchorConfigTest {

    @Test
    void anchorFieldsAreTypedAndConfigurableWithoutUnknownFieldFallback() throws Exception {
        WorldDef world = new ObjectMapper().readValue("""
                {"anchors":[{"id":"an_1","day":2,"hour":16,"minute":30,"event":"马车经过",
                  "missEffect":"错过押送","visible":false,"witnessedBy":["c_hero"],
                  "notice":"远处传来车铃","effects":{"flags":{"heard_bell":true}}}]}
                """, WorldDef.class);
        assertEquals(1, world.getAnchors().size());
        WorldDef.AnchorDef a = world.getAnchors().get(0);
        assertTrue(a.getUnknownFields().isEmpty(), "所有锚点字段都应有类型化配置，不应落入 unknown fields");
        assertEquals("an_1", a.getId());
        assertEquals(2, a.getDay());
        assertEquals(16, a.getHour());
        assertEquals(30, a.getMinute());
        assertEquals("马车经过", a.getEvent());
        assertEquals("错过押送", a.getMissEffect());
        assertEquals(false, a.getVisible());
        assertEquals(List.of("c_hero"), a.getWitnessedBy());
        assertEquals("远处传来车铃", a.getNotice());
        assertEquals(Map.of("heard_bell", true), a.getEffects().getFlags());
        assertFalse(a.getEffects().getFlags().containsKey("typo"));
    }
}
