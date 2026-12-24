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
import com.wanxiang.engine.repo.MembershipRepo;
import com.wanxiang.engine.repo.OrgKnowledgeRepo;
import com.wanxiang.engine.repo.TemplateRepo;
import com.wanxiang.engine.repo.TextBlockRepo;
import com.wanxiang.engine.repo.WorldFactRepo;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class JpaScenarioContentStoreTest {

    @Test
    void mapsAllContentTypesAndGuardsBlankQueries() {
        TemplateRepo templateRepo = mock(TemplateRepo.class);
        MembershipRepo membershipRepo = mock(MembershipRepo.class);
        OrgKnowledgeRepo orgKnowledgeRepo = mock(OrgKnowledgeRepo.class);
        WorldFactRepo worldFactRepo = mock(WorldFactRepo.class);
        TextBlockRepo textBlockRepo = mock(TextBlockRepo.class);
        JpaScenarioContentStore store = new JpaScenarioContentStore(
                templateRepo, membershipRepo, orgKnowledgeRepo, worldFactRepo, textBlockRepo,
                new TemplateMapper(), new MembershipMapper(), new OrgKnowledgeMapper(),
                new WorldFactMapper(), new TextBlockMapper());

        TemplateEntity template = TemplateEntity.builder().id("tpl").name("Template").data(Map.of("k", "v")).build();
        MembershipEntity membership = MembershipEntity.builder().id("m1").actorId("c_a").orgId("f_org").clearance(2).build();
        OrgKnowledgeEntity knowledge = OrgKnowledgeEntity.builder().id("k1").orgId("f_org").factId("f1").minClearance(2).build();
        WorldFactEntity fact = WorldFactEntity.builder().id("f1").text("Fact").keywords("kw").build();
        TextBlockEntity block = TextBlockEntity.builder().id("tb1").ownerType(OwnerType.ACTOR).ownerId("c_a")
                .field("persona").content("persona text").build();
        when(templateRepo.findById("tpl")).thenReturn(Optional.of(template));
        when(templateRepo.findAll()).thenReturn(List.of(template));
        when(templateRepo.save(any(TemplateEntity.class))).thenAnswer(inv -> inv.getArgument(0));
        when(membershipRepo.findByActorId("c_a")).thenReturn(List.of(membership));
        when(membershipRepo.save(any(MembershipEntity.class))).thenAnswer(inv -> inv.getArgument(0));
        when(membershipRepo.findById("m1")).thenReturn(Optional.of(membership));
        when(orgKnowledgeRepo.findByOrgIdAndMinClearanceLessThanEqual("f_org", 2)).thenReturn(List.of(knowledge));
        when(worldFactRepo.findById("f1")).thenReturn(Optional.of(fact));
        when(worldFactRepo.findAll()).thenReturn(List.of(fact));
        when(worldFactRepo.save(any(WorldFactEntity.class))).thenAnswer(inv -> inv.getArgument(0));
        when(textBlockRepo.findByOwnerIdAndField("c_a", "persona")).thenReturn(Optional.of(block));
        when(textBlockRepo.findAll()).thenReturn(List.of(block));
        when(textBlockRepo.save(any(TextBlockEntity.class))).thenAnswer(inv -> inv.getArgument(0));

        assertEquals("v", store.findTemplateById("tpl").orElseThrow().getData().get("k"));
        assertTrue(store.findTemplateById(" ").isEmpty());
        assertEquals(1, store.findAllTemplates().size());
        assertEquals("Template", store.saveTemplate(Template.builder().id("tpl").name("Template").build()).getName());

        assertEquals(1, store.findMembershipsByActorId("c_a").size());
        assertTrue(store.findMembershipsByActorId(" ").isEmpty());
        Membership savedMembership = store.saveMembership(Membership.builder().id("m1").actorId("c_a").orgId("f_org").build());
        assertEquals("c_a", savedMembership.getActorId());
        store.deleteMembership(savedMembership);
        verify(membershipRepo).delete(membership);

        assertEquals(1, store.findOrgKnowledgeByOrgIdAndMinClearanceLessThanEqual("f_org", 2).size());
        assertTrue(store.findOrgKnowledgeByOrgIdAndMinClearanceLessThanEqual(" ", 2).isEmpty());

        assertEquals("Fact", store.findWorldFactById("f1").orElseThrow().getText());
        assertTrue(store.findWorldFactById(" ").isEmpty());
        assertEquals(1, store.findAllWorldFacts().size());
        assertEquals("Fact", store.saveWorldFact(WorldFact.builder().id("f1").text("Fact").build()).getText());

        assertEquals("persona text", store.findTextBlockByOwnerIdAndField("c_a", "persona").orElseThrow().getContent());
        assertTrue(store.findTextBlockByOwnerIdAndField(null, "persona").isEmpty());
        assertEquals(1, store.findAllTextBlocks().size());
        assertEquals("persona text", store.saveTextBlock(TextBlock.builder().id("tb1").field("persona").content("persona text").build()).getContent());
        verify(orgKnowledgeRepo, never()).findByOrgIdAndMinClearanceLessThanEqual(" ", 2);
    }
}
