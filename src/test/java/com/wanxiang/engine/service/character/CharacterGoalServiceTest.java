package com.wanxiang.engine.service.character;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanxiang.engine.entity.Actor;
import com.wanxiang.engine.entity.ActorKind;
import com.wanxiang.engine.entity.Control;
import com.wanxiang.engine.entity.SaveState;
import com.wanxiang.engine.repo.ActorRepo;
import com.wanxiang.engine.service.ActorDirectory;
import com.wanxiang.engine.service.read.DefaultActorReader;
import com.wanxiang.engine.service.PrivateMessageService;
import com.wanxiang.engine.service.StateData;
import com.wanxiang.engine.service.knowledge.KnowledgeService;
import com.wanxiang.engine.service.knowledge.ObserverTextSanitizer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class CharacterGoalServiceTest {

    private final ObjectMapper om = new ObjectMapper();
    private Actor mom;
    private Actor son;
    private Actor hero;
    private ActorDirectory dir;
    private PrivateMessageService privateMessageService;
    private KnowledgeService knowledgeService;
    private ObserverTextSanitizer observerTextSanitizer;
    private CharacterGoalService service;
    private SaveState st;

    @BeforeEach
    void setUp() {
        mom = Actor.builder().id("c_mom").name("妈妈").kind(ActorKind.INDIVIDUAL).control(Control.AI).data(new HashMap<>()).build();
        son = Actor.builder().id("c_son").name("儿子").kind(ActorKind.INDIVIDUAL).control(Control.AI).data(new HashMap<>()).build();
        hero = Actor.builder().id("c_hero").name("沈砚").kind(ActorKind.INDIVIDUAL).control(Control.PLAYER).data(new HashMap<>()).build();
        dir = mock(ActorDirectory.class);
        when(dir.find(anyString())).thenAnswer(inv -> {
            String k = inv.getArgument(0);
            if (k == null) return null;
            if (k.equals(mom.getId()) || k.equals(mom.getName())) return mom;
            if (k.equals(son.getId()) || k.equals(son.getName())) return son;
            if (k.equals(hero.getId()) || k.equals(hero.getName())) return hero;
            return null;
        });
        when(dir.nameOf(anyString())).thenAnswer(inv -> {
            String id = inv.getArgument(0);
            if (mom.getId().equals(id)) return mom.getName();
            if (son.getId().equals(id)) return son.getName();
            if (hero.getId().equals(id)) return hero.getName();
            return id;
        });
        when(dir.resolveActor(anyString())).thenAnswer(inv -> {
            String k = inv.getArgument(0);
            if (k != null && (k.equals(mom.getName()) || k.equals(mom.getId()))) return mom.getId();
            return null;
        });
        privateMessageService = mock(PrivateMessageService.class);
        when(privateMessageService.isContactable(any(), anyString())).thenReturn(true);
        knowledgeService = mock(KnowledgeService.class);
        when(knowledgeService.displayNameFor(any(), any())).thenAnswer(inv -> {
            Actor subject = inv.getArgument(1);
            return subject == null ? "" : subject.getName();
        });
        observerTextSanitizer = mock(ObserverTextSanitizer.class);
        when(observerTextSanitizer.sanitizeForObserver(any(), any(), anyString())).thenAnswer(inv -> inv.getArgument(2));
        service = new CharacterGoalService(dir, privateMessageService, new CharacterGoalViewAssembler(dir, knowledgeService, observerTextSanitizer));
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("turnNo", 0);
        data.put("npcStatus", new LinkedHashMap<>());
        st = SaveState.builder().slot("slot1").day(1).hour(8).minute(0)
                .playerId(hero.getId()).locationId("r_home").data(data).build();
    }

    private CharacterAgentService.AgentContribution contribution(Actor a, List<Map<String, Object>> proposals,
                                                                 List<Map<String, Object>> updates) {
        return new CharacterAgentService.AgentContribution(a.getId(), a.getName(), null, null, null, null, null,
                List.of(), false, List.of(), proposals == null ? List.of() : proposals,
                updates == null ? List.of() : updates);
    }

    @Test
    @SuppressWarnings("unchecked")
    void proposalThenTargetDecidesConditionalAndChangesOnlyOwnGoal() {
        List<Map<String, Object>> raw = new ArrayList<>();
        raw.add(Map.of(
                "target", "儿子",
                "topic", "转校",
                "argument", "市里的学校升学率更高，我已经联系好了",
                "offer", "每周接送你",
                "suggestedGoal", "转学到市里更好的学校",
                "suggestedSteps", List.of("准备材料", "参加入学考试"),
                "evidence", "本回合母子对话"));
        List<Map<String, Object>> proposals = service.sanitizeProposals(st, mom, raw);
        assertEquals(1, proposals.size());
        assertEquals("c_son", proposals.get(0).get("targetId"));
        service.applyAgentOutputs(st, List.of(contribution(mom, proposals, List.of())), 1);
        Map<String, Object> pending = StateData.map(st, CharacterGoalService.PROPOSALS_KEY);
        assertEquals(1, pending.size());
        String pid = String.valueOf(pending.keySet().iterator().next());
        assertTrue(service.pendingProposalTargetIds(st).contains("c_son"));
        assertEquals(1, service.pendingProposalsFor(st, "c_son").size());
        // 提议方（妈妈）能看到自己发出的提议与承诺；无关角色/目标看不到
        List<Map<String, Object>> momSent = service.sentProposalsFor(st, "c_mom");
        assertEquals(1, momSent.size());
        assertEquals("pending", momSent.get(0).get("status"));
        assertEquals("每周接送你", momSent.get(0).get("offer"));
        assertEquals("转学到市里更好的学校", momSent.get(0).get("suggestedGoal"));
        assertTrue(service.sentProposalsFor(st, "c_hero").isEmpty());

        // 越权：妈妈不能替儿子接受/修改儿子的目标
        Map<String, Object> forged = Map.of("proposalId", pid, "decision", "accepted", "goalAction", "add", "newGoal", "转学");
        assertTrue(service.sanitizeGoalUpdates(st, mom, List.of(forged)).isEmpty());
        // 无关角色也不能回应发给儿子的提案
        assertTrue(service.sanitizeGoalUpdates(st, hero, List.of(forged)).isEmpty());

        // 儿子自己决定：有条件接受
        Map<String, Object> upd = new LinkedHashMap<>();
        upd.put("proposalId", pid);
        upd.put("decision", "conditional");
        upd.put("goalAction", "add");
        upd.put("newGoal", "转学到市里更好的学校");
        upd.put("steps", List.of("准备材料", "参加入学考试"));
        upd.put("condition", "先解决奖学金问题");
        upd.put("reason", "不想增加家里负担");
        List<Map<String, Object>> updates = service.sanitizeGoalUpdates(st, son, List.of(upd));
        assertEquals(1, updates.size());
        service.applyAgentOutputs(st, List.of(contribution(son, List.of(), updates)), 2);

        Map<String, Object> p = (Map<String, Object>) StateData.map(st, CharacterGoalService.PROPOSALS_KEY).get(pid);
        assertEquals("conditional", p.get("status"));
        List<Map<String, Object>> goals = service.activeGoals(st, "c_son");
        assertEquals(1, goals.size());
        Map<String, Object> goal = goals.get(0);
        assertEquals("转学到市里更好的学校", goal.get("text"));
        assertEquals("先解决奖学金问题", goal.get("condition"));
        assertEquals("先解决奖学金问题", ((List<?>) goal.get("steps")).get(0));
        assertTrue(service.activeGoals(st, "c_mom").isEmpty());
        String ctx = service.contextBlock(st);
        assertTrue(ctx.contains("儿子 有条件接受"), ctx);
        assertFalse(ctx.contains("玩家"));
        assertTrue(String.valueOf(st.getData().get(CharacterGoalService.NOTICES_KEY)).contains("有条件接受"));
        // 提议方后续能看到对方的决定、条件与理由，避免忘记自己的承诺
        List<Map<String, Object>> momAfter = service.sentProposalsFor(st, "c_mom");
        assertEquals(1, momAfter.size());
        assertEquals("conditional", momAfter.get(0).get("status"));
        assertEquals("conditional", momAfter.get(0).get("decision"));
        assertEquals("先解决奖学金问题", momAfter.get(0).get("condition"));
        assertEquals("不想增加家里负担", momAfter.get(0).get("reason"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void playerProposalIsDecidedByPlayerAndExpiresWhenIgnored() {
        List<Map<String, Object>> proposals = service.sanitizeProposals(st, mom, List.of(Map.of(
                "target", "沈砚",
                "topic", "帮我送信",
                "argument", "只有你能进邮局",
                "suggestedGoal", "帮妈妈去邮局寄信",
                "suggestedSteps", List.of("去邮局", "寄信"))));
        service.applyAgentOutputs(st, List.of(contribution(mom, proposals, List.of())), 1);
        assertEquals(1, service.pendingProposalsFor(st, "c_hero").size());
        String pid = String.valueOf(service.pendingProposalsFor(st, "c_hero").get(0).get("id"));

        // 非法决定/有条件但没条件被拒绝
        assertThrows(IllegalArgumentException.class,
                () -> service.decidePlayerProposal(st, pid, Map.of("decision", "maybe")));
        assertThrows(IllegalArgumentException.class,
                () -> service.decidePlayerProposal(st, pid, Map.of("decision", "conditional")));
        Map<String, Object> res = service.decidePlayerProposal(st, pid, Map.of("decision", "accepted"));
        assertEquals("accepted", res.get("decision"));
        assertEquals(1, service.activeGoals(st, "c_hero").size());
        assertEquals("帮妈妈去邮局寄信", service.activeGoals(st, "c_hero").get(0).get("text"));
        assertEquals(0, service.pendingProposalsFor(st, "c_hero").size());
        List<Map<String, Object>> sentAfterAccept = service.sentProposalsFor(st, "c_mom");
        assertTrue(sentAfterAccept.stream().anyMatch(p -> "accepted".equals(p.get("status"))
                && "帮妈妈去邮局寄信".equals(p.get("suggestedGoal"))));
        // 同一提案不能重复决定
        assertThrows(IllegalArgumentException.class,
                () -> service.decidePlayerProposal(st, pid, Map.of("decision", "rejected")));

        // 过期未回应
        List<Map<String, Object>> more = service.sanitizeProposals(st, mom, List.of(Map.of(
                "target", "儿子", "topic", "早起", "argument", "早起身体好")));
        service.applyAgentOutputs(st, List.of(contribution(mom, more, List.of())), 3);
        String oldPid = String.valueOf(service.pendingProposalsFor(st, "c_son").get(0).get("id"));
        service.applyAgentOutputs(st, List.of(), 6);
        Map<String, Object> old = (Map<String, Object>) StateData.map(st, CharacterGoalService.PROPOSALS_KEY).get(oldPid);
        assertEquals("expired", old.get("status"));
        assertTrue(service.pendingProposalsFor(st, "c_son").isEmpty());
    }

    @Test
    @SuppressWarnings("unchecked")
    void repeatedProposalAndRejectDoNotChangeGoalAndParserReadsNewFields() {
        ActorRepo parserRepo = mock(ActorRepo.class);
        when(parserRepo.findById("c_mom")).thenReturn(Optional.of(mom));
        AgentResponseParser parser = new AgentResponseParser(om, new DefaultActorReader(parserRepo));
        String raw = """
                {"actor":"c_mom","speech":"去市里读书吧","action":"递过报名表",
                 "influence_proposals":[{"target":"c_son","topic":"转校","argument":"市里学校更好","suggestedGoal":"转学","suggestedSteps":["准备材料"]}],
                 "goal_updates":[]}
                """;
        CharacterAgentService.AgentContribution parsed = parser.parse(mom, raw);
        assertNotNull(parsed);
        assertEquals(1, parsed.influenceProposals().size());
        assertEquals("c_son", parsed.influenceProposals().get(0).get("target"));
        assertEquals("转学", parsed.influenceProposals().get(0).get("suggestedGoal"));

        List<Map<String, Object>> proposals = service.sanitizeProposals(st, mom, parsed.influenceProposals());
        service.applyAgentOutputs(st, List.of(contribution(mom, proposals, List.of())), 1);
        assertEquals(1, StateData.map(st, CharacterGoalService.PROPOSALS_KEY).size());
        // 同一对角色/同一主题重复提案被拒绝
        List<Map<String, Object>> dup = service.sanitizeProposals(st, mom, parsed.influenceProposals());
        assertTrue(dup.isEmpty());
        String pid = String.valueOf(StateData.map(st, CharacterGoalService.PROPOSALS_KEY).keySet().iterator().next());
        Map<String, Object> reject = Map.of("proposalId", pid, "decision", "rejected", "reason", "我想留在原学校");
        service.applyAgentOutputs(st, List.of(contribution(son, List.of(), service.sanitizeGoalUpdates(st, son, List.of(reject)))), 2);
        Map<String, Object> p = (Map<String, Object>) StateData.map(st, CharacterGoalService.PROPOSALS_KEY).get(pid);
        assertEquals("rejected", p.get("status"));
        assertTrue(service.activeGoals(st, "c_son").isEmpty());
        assertTrue(String.valueOf(st.getData().get(CharacterGoalService.NOTICES_KEY)).contains("拒绝了"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void playerCanSubmitProposalToAiAndAiDecidesOwnGoal() {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("target", "妈妈");
        body.put("topic", "今晚早点休息");
        body.put("argument", "你明早还要去市场，先睡一会儿吧");
        body.put("offer", "我来收拾摊位");
        body.put("suggestedGoal", "今晚提前收摊休息");
        body.put("suggestedSteps", List.of("收拾摊位", "早点回家"));
        Map<String, Object> res = service.submitPlayerProposal(st, body);
        assertEquals(true, res.get("sent"));
        assertTrue(res.get("proposal") instanceof Map<?, ?>);
        String pid = String.valueOf(((Map<?, ?>) res.get("proposal")).get("id"));
        assertEquals(1, service.pendingProposalsFor(st, "c_mom").size());
        assertEquals("沈砚", service.pendingProposalsFor(st, "c_mom").get(0).get("from"));
        assertEquals(1, ((List<?>) service.publicPlayerState(st).get("outgoingProposals")).size());
        assertTrue(service.activeGoals(st, "c_mom").isEmpty());

        // AI 目标自己决定接受，只能改自己的目标
        Map<String, Object> upd = new LinkedHashMap<>();
        upd.put("proposalId", pid);
        upd.put("decision", "accepted");
        upd.put("goalAction", "add");
        upd.put("newGoal", "今晚提前收摊休息");
        List<Map<String, Object>> updates = service.sanitizeGoalUpdates(st, mom, List.of(upd));
        assertEquals(1, updates.size());
        service.applyAgentOutputs(st, List.of(contribution(mom, List.of(), updates)), 1);
        assertEquals(1, service.activeGoals(st, "c_mom").size());
        assertTrue(service.activeGoals(st, "c_hero").isEmpty());
        assertTrue(((List<?>) service.publicPlayerState(st).get("outgoingProposals")).isEmpty());

        // 非联系人目标被拒绝
        when(privateMessageService.isContactable(any(), anyString())).thenReturn(false);
        assertThrows(IllegalArgumentException.class, () -> service.submitPlayerProposal(st, body));
    }

    @Test
    void playerPublicProposalViewUsesPlayerPerspectiveNamesAndSanitizedText() {
        when(knowledgeService.displayNameFor("c_hero", mom)).thenReturn("红围巾女人");
        when(observerTextSanitizer.sanitizeForObserver(any(), any(), anyString()))
                .thenAnswer(inv -> ((String) inv.getArgument(2)).replace("真名", "化名"));
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("target", "妈妈");
        body.put("topic", "关于真名的计划");
        body.put("argument", "这是真名相关的理由");
        body.put("suggestedGoal", "听真名的安排");
        body.put("suggestedSteps", List.of("跟真名走"));
        Map<String, Object> res = service.submitPlayerProposal(st, body);
        Map<?, ?> proposal = (Map<?, ?>) res.get("proposal");
        assertEquals("红围巾女人", proposal.get("to"));
        assertEquals("关于化名的计划", proposal.get("topic"));
        assertTrue(String.valueOf(proposal.get("argument")).contains("化名"));
        List<?> outgoing = (List<?>) service.publicPlayerState(st).get("outgoingProposals");
        assertEquals(1, outgoing.size());
        Map<?, ?> pv = (Map<?, ?>) outgoing.get(0);
        assertEquals("红围巾女人", pv.get("to"));
        assertEquals("这是化名相关的理由", pv.get("argument"));
        assertEquals(List.of("跟化名走"), pv.get("suggestedSteps"));
    }
}
