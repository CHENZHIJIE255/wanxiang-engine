package com.wanxiang.engine.domain.agent;

import java.util.List;

/** 单个角色 Agent 本回合产出的结构化贡献。 */
public record AgentContribution(String actorId, String actorName, String speech, String action,
                                String intent, String emotion, String memoryNote,
                                List<AgentRelation> relations, boolean agendaAdvance,
                                List<String> grantedSecrets,
                                List<InfluenceProposal> influenceProposals,
                                List<GoalUpdate> goalUpdates,
                                List<AgentPrivateMessage> privateMessages,
                                List<CombatInitiation> combatInitiations) {
    public AgentContribution {
        relations = relations == null ? List.of() : List.copyOf(relations);
        grantedSecrets = grantedSecrets == null ? List.of() : List.copyOf(grantedSecrets);
        influenceProposals = influenceProposals == null ? List.of() : List.copyOf(influenceProposals);
        goalUpdates = goalUpdates == null ? List.of() : List.copyOf(goalUpdates);
        privateMessages = privateMessages == null ? List.of() : List.copyOf(privateMessages);
        combatInitiations = combatInitiations == null ? List.of() : List.copyOf(combatInitiations);
    }

    public AgentContribution(String actorId, String actorName, String speech, String action,
                             String intent, String emotion, String memoryNote,
                             List<AgentRelation> relations, boolean agendaAdvance,
                             List<String> grantedSecrets) {
        this(actorId, actorName, speech, action, intent, emotion, memoryNote, relations, agendaAdvance,
                grantedSecrets, List.of(), List.of(), List.of(), List.of());
    }

    public AgentContribution(String actorId, String actorName, String speech, String action,
                             String intent, String emotion, String memoryNote,
                             List<AgentRelation> relations, boolean agendaAdvance,
                             List<String> grantedSecrets,
                             List<InfluenceProposal> influenceProposals,
                             List<GoalUpdate> goalUpdates) {
        this(actorId, actorName, speech, action, intent, emotion, memoryNote, relations, agendaAdvance,
                grantedSecrets, influenceProposals, goalUpdates, List.of(), List.of());
    }

    public AgentContribution(String actorId, String actorName, String speech, String action,
                             String intent, String emotion, String memoryNote,
                             List<AgentRelation> relations, boolean agendaAdvance,
                             List<String> grantedSecrets,
                             List<InfluenceProposal> influenceProposals,
                             List<GoalUpdate> goalUpdates,
                             List<AgentPrivateMessage> privateMessages) {
        this(actorId, actorName, speech, action, intent, emotion, memoryNote, relations, agendaAdvance,
                grantedSecrets, influenceProposals, goalUpdates, privateMessages, List.of());
    }
}
