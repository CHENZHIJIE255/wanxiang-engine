package com.wanxiang.engine.adapter.persistence;

import com.wanxiang.engine.adapter.persistence.entity.AttitudeEntity;
import com.wanxiang.engine.adapter.persistence.entity.BeliefEntity;
import com.wanxiang.engine.adapter.persistence.entity.ThreadItemEntity;
import com.wanxiang.engine.domain.actor.Attitude;
import com.wanxiang.engine.domain.actor.Belief;
import com.wanxiang.engine.domain.thread.ThreadItem;
import com.wanxiang.engine.domain.shared.BeliefLayer;
import com.wanxiang.engine.domain.shared.TruthValue;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AttitudeBeliefThreadMapperTest {

    private final AttitudeMapper attitudeMapper = new AttitudeMapper();
    private final BeliefMapper beliefMapper = new BeliefMapper();
    private final ThreadItemMapper threadMapper = new ThreadItemMapper();

    @Test
    void mapsAllFieldsAndDefaults() {
        AttitudeEntity ae = AttitudeEntity.builder().id("a1").observerId("c_a").targetId("c_b").deed("d")
                .sentiment(0.5).confidence(0.8).source("witness").eventId("e1").day(3).build();
        Attitude attitude = attitudeMapper.toDomain(ae);
        assertEquals("c_a", attitude.getObserverId());
        assertEquals(0.8, attitude.getConfidence());
        assertEquals("witness", attitudeMapper.toEntity(attitude).getSource());
        assertNull(attitudeMapper.toDomain(null));
        assertNull(attitudeMapper.toEntity(null));

        BeliefEntity be = BeliefEntity.builder().id("b1").holderId("c_a").text("truth").layer(BeliefLayer.CURRENT)
                .certainty(0.7).truthValue(TruthValue.UNKNOWN).source("heard").falsifiable(false).factId("f1").build();
        Belief belief = beliefMapper.toDomain(be);
        assertEquals("truth", belief.getText());
        assertEquals(BeliefLayer.CURRENT, belief.getLayer());
        assertEquals(TruthValue.UNKNOWN, belief.getTruthValue());
        assertFalse(belief.isFalsifiable());
        assertFalse(beliefMapper.toEntity(belief).isFalsifiable());
        assertTrue(beliefMapper.toDomain(BeliefEntity.builder().id("b2").holderId("c_a").text("t").build()).isFalsifiable());
        assertNull(beliefMapper.toDomain(null));
        assertNull(beliefMapper.toEntity(null));

        ThreadItemEntity te = ThreadItemEntity.builder().id("t1").text("promise").expires("later").status("open").build();
        ThreadItem item = threadMapper.toDomain(te);
        assertEquals("promise", item.getText());
        assertEquals("open", threadMapper.toEntity(item).getStatus());
        assertNull(threadMapper.toDomain(null));
        assertNull(threadMapper.toEntity(null));
    }
}
