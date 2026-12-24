package com.wanxiang.engine.adapter.persistence;

import com.wanxiang.engine.adapter.persistence.entity.MembershipEntity;
import com.wanxiang.engine.adapter.persistence.entity.OrgKnowledgeEntity;
import com.wanxiang.engine.adapter.persistence.entity.TemplateEntity;
import com.wanxiang.engine.adapter.persistence.entity.TextBlockEntity;
import com.wanxiang.engine.adapter.persistence.entity.WorldFactEntity;
import com.wanxiang.engine.domain.content.Membership;
import com.wanxiang.engine.domain.content.OrgKnowledge;
import com.wanxiang.engine.domain.content.Template;
import com.wanxiang.engine.domain.content.TextBlock;
import com.wanxiang.engine.domain.content.WorldFact;
import com.wanxiang.engine.domain.shared.OwnerType;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ScenarioContentMapperTest {

    private final TemplateMapper templateMapper = new TemplateMapper();
    private final MembershipMapper membershipMapper = new MembershipMapper();
    private final OrgKnowledgeMapper orgKnowledgeMapper = new OrgKnowledgeMapper();
    private final TextBlockMapper textBlockMapper = new TextBlockMapper();
    private final WorldFactMapper worldFactMapper = new WorldFactMapper();

    @Test
    void mapsAllContentModelsAndDeepCopiesTemplateData() {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("tags", new ArrayList<>(List.of("a")));
        TemplateEntity te = TemplateEntity.builder().id("t1").name("Tpl").data(data).build();
        Template template = templateMapper.toDomain(te);
        assertEquals("Tpl", template.getName());
        template.getData().put("extra", "x");
        ((List<?>) template.getData().get("tags")).clear();
        assertFalse(te.getData().containsKey("extra"));
        assertEquals(1, ((List<?>) te.getData().get("tags")).size());
        assertNotSame(template.getData(), templateMapper.toEntity(template).getData());

        MembershipEntity me = MembershipEntity.builder().id("m1").actorId("c_a").orgId("f_o").role("spy")
                .clearance(3).sinceDay(2).build();
        Membership membership = membershipMapper.toDomain(me);
        assertEquals("f_o", membership.getOrgId());
        assertEquals(3, membership.getClearance());
        assertEquals("spy", membershipMapper.toEntity(membership).getRole());

        OrgKnowledgeEntity ke = OrgKnowledgeEntity.builder().id("k1").orgId("f_o").factId("f1")
                .minClearance(2).source("file").confidence(0.9).build();
        OrgKnowledge knowledge = orgKnowledgeMapper.toDomain(ke);
        assertEquals("f1", knowledge.getFactId());
        assertEquals(0.9, orgKnowledgeMapper.toEntity(knowledge).getConfidence());

        TextBlockEntity be = TextBlockEntity.builder().id("tb1").ownerType(OwnerType.ACTOR).ownerId("c_a")
                .field("secrets").content("secret").gmOnly(true).build();
        TextBlock block = textBlockMapper.toDomain(be);
        assertEquals(OwnerType.ACTOR, block.getOwnerType());
        assertTrue(block.isGmOnly());
        assertEquals("secret", textBlockMapper.toEntity(block).getContent());

        WorldFactEntity fe = WorldFactEntity.builder().id("f1").text("truth").lockedUntil("n1").keywords("kw").build();
        WorldFact fact = worldFactMapper.toDomain(fe);
        assertEquals("n1", fact.getLockedUntil());
        assertEquals("kw", worldFactMapper.toEntity(fact).getKeywords());

        assertNull(templateMapper.toDomain(null));
        assertNull(templateMapper.toEntity(null));
        assertNull(membershipMapper.toDomain(null));
        assertNull(membershipMapper.toEntity(null));
        assertNull(orgKnowledgeMapper.toDomain(null));
        assertNull(orgKnowledgeMapper.toEntity(null));
        assertNull(textBlockMapper.toDomain(null));
        assertNull(textBlockMapper.toEntity(null));
        assertNull(worldFactMapper.toDomain(null));
        assertNull(worldFactMapper.toEntity(null));
    }
}
