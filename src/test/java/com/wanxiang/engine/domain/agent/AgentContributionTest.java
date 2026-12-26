package com.wanxiang.engine.domain.agent;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class AgentContributionTest {

    @Test
    void defensivelyCopiesMutableListsAndNormalizesNulls() {
        List<String> granted = new ArrayList<>(List.of("sec_1"));
        List<AgentRelation> relations = new ArrayList<>();
        relations.add(new AgentRelation(null, null, null, "attitude", null, null, null,
                null, null, null, null, null, null, null, null));
        List<InfluenceProposal> proposals = new ArrayList<>();
        proposals.add(new InfluenceProposal("target", "topic", "argument", null, null, null, null));
        List<GoalUpdate> goalUpdates = new ArrayList<>();
        goalUpdates.add(new GoalUpdate("p1", "accepted", null, null, null, null, null));
        List<AgentPrivateMessage> messages = new ArrayList<>();
        messages.add(new AgentPrivateMessage("target", "text", "info", null));

        AgentContribution contribution = new AgentContribution(
                "c_1", "角色", null, null, null, null, null,
                relations, false, granted, proposals, goalUpdates, messages);

        granted.add("sec_2");
        relations.add(new AgentRelation(null, null, null, "attitude", null, null, null,
                null, null, null, null, null, null, null, null));
        proposals.clear();
        goalUpdates.add(new GoalUpdate("p2", "rejected", null, null, null, null, null));
        messages.clear();

        assertEquals(List.of("sec_1"), contribution.grantedSecrets());
        assertEquals(1, contribution.relations().size());
        assertEquals(1, contribution.influenceProposals().size());
        assertEquals(1, contribution.goalUpdates().size());
        assertEquals(1, contribution.privateMessages().size());
        assertThrows(UnsupportedOperationException.class, () -> contribution.relations().add(null));

        AgentContribution empty = new AgentContribution(
                "c_2", "空", null, null, null, null, null,
                null, false, null, null, null, null);
        assertTrue(empty.relations().isEmpty());
        assertTrue(empty.grantedSecrets().isEmpty());
        assertTrue(empty.influenceProposals().isEmpty());
        assertTrue(empty.goalUpdates().isEmpty());
        assertTrue(empty.privateMessages().isEmpty());
        assertTrue(empty.combatInitiations().isEmpty());
    }

    @Test
    void copiesCombatInitiationsDefensively() {
        List<CombatInitiation> initiations = new ArrayList<>();
        initiations.add(new CombatInitiation(List.of("c_target"), List.of(), List.of("c_ally"), "attack"));
        AgentContribution contribution = new AgentContribution(
                "c_1", "角色", null, null, null, null, null,
                null, false, null, null, null, null, initiations);
        initiations.clear();
        assertEquals(1, contribution.combatInitiations().size());
        assertEquals(List.of("c_target"), contribution.combatInitiations().get(0).targets());
        assertThrows(UnsupportedOperationException.class, () -> contribution.combatInitiations().add(null));
        assertThrows(IllegalArgumentException.class, () -> new CombatInitiation(List.of(), List.of(), List.of(), ""));
    }
}
