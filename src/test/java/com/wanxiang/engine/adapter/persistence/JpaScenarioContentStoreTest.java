package com.wanxiang.engine.adapter.persistence;

import com.wanxiang.engine.entity.Membership;
import com.wanxiang.engine.entity.OrgKnowledge;
import com.wanxiang.engine.repo.MembershipRepo;
import com.wanxiang.engine.repo.OrgKnowledgeRepo;
import com.wanxiang.engine.repo.TemplateRepo;
import com.wanxiang.engine.repo.TextBlockRepo;
import com.wanxiang.engine.repo.WorldFactRepo;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class JpaScenarioContentStoreTest {

    @Test
    void queriesMembershipsAndOrgKnowledgeWithBlankGuards() {
        TemplateRepo templateRepo = mock(TemplateRepo.class);
        MembershipRepo membershipRepo = mock(MembershipRepo.class);
        OrgKnowledgeRepo orgKnowledgeRepo = mock(OrgKnowledgeRepo.class);
        WorldFactRepo worldFactRepo = mock(WorldFactRepo.class);
        TextBlockRepo textBlockRepo = mock(TextBlockRepo.class);
        JpaScenarioContentStore store = new JpaScenarioContentStore(
                templateRepo, membershipRepo, orgKnowledgeRepo, worldFactRepo, textBlockRepo);

        Membership membership = Membership.builder().id("m1").actorId("c_a").orgId("f_org").clearance(2).build();
        OrgKnowledge knowledge = OrgKnowledge.builder().id("k1").orgId("f_org").factId("f1").minClearance(2).build();
        when(membershipRepo.findByActorId("c_a")).thenReturn(List.of(membership));
        when(orgKnowledgeRepo.findByOrgIdAndMinClearanceLessThanEqual("f_org", 2)).thenReturn(List.of(knowledge));

        assertEquals(1, store.findMembershipsByActorId("c_a").size());
        assertEquals(1, store.findOrgKnowledgeByOrgIdAndMinClearanceLessThanEqual("f_org", 2).size());
        assertTrue(store.findMembershipsByActorId(" ").isEmpty());
        assertTrue(store.findOrgKnowledgeByOrgIdAndMinClearanceLessThanEqual(" ", 2).isEmpty());
        verify(membershipRepo, never()).findByActorId(" ");
        verify(orgKnowledgeRepo, never()).findByOrgIdAndMinClearanceLessThanEqual(" ", 2);
    }
}
