package com.wanxiang.engine.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanxiang.engine.entity.Actor;
import com.wanxiang.engine.entity.ActorKind;
import com.wanxiang.engine.entity.Control;
import com.wanxiang.engine.entity.EventActor;
import com.wanxiang.engine.entity.SaveState;
import com.wanxiang.engine.repo.ActorRepo;
import com.wanxiang.engine.repo.EventActorRepo;
import com.wanxiang.engine.service.read.DefaultActorReader;
import com.wanxiang.engine.service.character.AgentResponseParser;
import com.wanxiang.engine.service.character.CharacterAgentService;
import com.wanxiang.engine.service.knowledge.KnowledgeService;
import com.wanxiang.engine.service.knowledge.KnowledgeValidator;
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

class PrivateMessageServiceTest {

    private final ObjectMapper om = new ObjectMapper();
    private Actor mom;
    private Actor son;
    private Actor hero;
    private Actor locked;
    private ActorDirectory dir;
    private EventActorRepo eventActorRepo;
    private ActorLocationService actorLocationService;
    private KnowledgeService knowledgeService;
    private ObserverTextSanitizer observerTextSanitizer;
    private KnowledgeValidator knowledgeValidator;
    private PrivateMessageService service;
    private SaveState st;

    @BeforeEach
    void setUp() {
        mom = Actor.builder().id("c_mom").name("妈妈").kind(ActorKind.INDIVIDUAL).control(Control.AI).data(new HashMap<>()).build();
        son = Actor.builder().id("c_son").name("儿子").kind(ActorKind.INDIVIDUAL).control(Control.AI).data(new HashMap<>()).build();
        hero = Actor.builder().id("c_hero").name("沈砚").kind(ActorKind.INDIVIDUAL).control(Control.PLAYER).data(new HashMap<>()).build();
        locked = Actor.builder().id("c_locked").name("监狱的希特勒").kind(ActorKind.INDIVIDUAL).control(Control.AI)
                .data(new HashMap<>(Map.of("known", true, "role", "在监狱服刑的政客"))).build();
        dir = mock(ActorDirectory.class);
        when(dir.find(anyString())).thenAnswer(inv -> {
            String k = inv.getArgument(0);
            if (k == null) return null;
            if (k.equals(mom.getId()) || k.equals(mom.getName())) return mom;
            if (k.equals(son.getId()) || k.equals(son.getName())) return son;
            if (k.equals(hero.getId()) || k.equals(hero.getName())) return hero;
            if (k.equals(locked.getId()) || k.equals(locked.getName())) return locked;
            return null;
        });
        when(dir.resolveActor(anyString())).thenAnswer(inv -> {
            String k = inv.getArgument(0);
            if (k == null) return null;
            if (k.equals(mom.getId()) || k.equals(mom.getName())) return mom.getId();
            if (k.equals(son.getId()) || k.equals(son.getName())) return son.getId();
            if (k.equals(hero.getId()) || k.equals(hero.getName())) return hero.getId();
            if (k.equals(locked.getId()) || k.equals(locked.getName())) return locked.getId();
            return null;
        });
        when(dir.findAll()).thenReturn(List.of(hero, mom, son, locked));
        knowledgeValidator = mock(KnowledgeValidator.class);
        when(knowledgeValidator.checkPromptLeak(any(), any(), any())).thenReturn(List.of());
        eventActorRepo = mock(EventActorRepo.class);
        when(eventActorRepo.findByActorId(anyString())).thenReturn(List.of());
        when(eventActorRepo.findByEventId(anyString())).thenReturn(List.of());
        actorLocationService = mock(ActorLocationService.class);
        when(actorLocationService.currentPlayerRegionId(any())).thenReturn("");
        when(actorLocationService.effectiveRegionId(any(), any())).thenReturn("");
        knowledgeService = mock(KnowledgeService.class);
        when(knowledgeService.displayNameFor(any(), any())).thenAnswer(inv -> {
            Actor subject = inv.getArgument(1);
            return subject == null ? "" : subject.getName();
        });
        observerTextSanitizer = mock(ObserverTextSanitizer.class);
        when(observerTextSanitizer.sanitizeForObserver(any(), any(), anyString())).thenAnswer(inv -> inv.getArgument(2));
        service = new PrivateMessageService(om, dir, knowledgeValidator, eventActorRepo, actorLocationService, knowledgeService, observerTextSanitizer);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("turnNo", 0);
        data.put("npcStatus", new LinkedHashMap<>());
        data.put("party", new ArrayList<>(List.of(mom.getId(), son.getId())));
        st = SaveState.builder().slot("slot1").day(1).hour(8).minute(0)
                .playerId(hero.getId()).locationId("r_home").data(data).build();
    }

    private CharacterAgentService.AgentContribution contribution(Actor a, List<Map<String, Object>> msgs) {
        return new CharacterAgentService.AgentContribution(a.getId(), a.getName(), null, null, null, null, null,
                List.of(), false, List.of(), List.of(), List.of(), msgs == null ? List.of() : msgs);
    }

    @Test
    @SuppressWarnings("unchecked")
    void privateMessagesAreDeliveredOnlyToTargetAndThreadCapsStopLoops() {
        ActorRepo parserRepo = mock(ActorRepo.class);
        when(parserRepo.findById("c_mom")).thenReturn(Optional.of(mom));
        AgentResponseParser parser = new AgentResponseParser(om, new DefaultActorReader(parserRepo));
        String raw = """
                {"actor":"c_mom","private_messages":[{"to":"儿子","text":"放学别走，妈妈有话跟你说","purpose":"question","expectsReply":true},
                {"to":"c_son","text":"顺便把书包收好","purpose":"info"}]}
                """;
        CharacterAgentService.AgentContribution parsed = parser.parse(mom, raw);
        assertNotNull(parsed);
        assertEquals(2, parsed.privateMessages().size());
        List<Map<String, Object>> safe = service.sanitizeMessages(st, mom, parsed.privateMessages());
        assertEquals(2, safe.size());
        service.applyAgentOutputs(st, List.of(contribution(mom, safe)), 1);
        List<Map<String, Object>> inbox = service.pendingFor(st, "c_son");
        assertEquals(2, inbox.size());
        assertTrue(inbox.stream().allMatch(m -> "妈妈".equals(m.get("fromName"))));
        assertTrue(service.pendingFor(st, "c_hero").isEmpty());
        assertTrue(service.pendingFor(st, "c_mom").isEmpty());
        // 发送方能看到自己发出的私聊及状态；收件人/无关角色看不到发送记录
        List<Map<String, Object>> momSent = service.sentMessagesFor(st, "c_mom");
        assertEquals(2, momSent.size());
        assertTrue(momSent.stream().allMatch(m -> "c_son".equals(m.get("toId")) && "pending".equals(m.get("status"))));
        assertTrue(momSent.stream().allMatch(m -> "儿子".equals(m.get("toName"))));
        assertTrue(service.sentMessagesFor(st, "c_son").isEmpty());
        assertTrue(service.sentMessagesFor(st, "c_hero").isEmpty());

        // 儿子回复 2 条：妈妈发来的 pending 标记 replied；总数达到 4，AI 线程封闭
        List<Map<String, Object>> sonRaw = List.of(
                Map.of("to", "c_mom", "text", "好，我等你", "purpose", "question", "expectsReply", true),
                Map.of("to", "c_mom", "text", "书包已经收好了", "purpose", "info"));
        service.applyAgentOutputs(st, List.of(contribution(son, service.sanitizeMessages(st, son, sonRaw))), 2);
        List<Map<String, Object>> momInbox = service.pendingFor(st, "c_mom");
        assertEquals(2, momInbox.size());
        assertTrue(service.pendingFor(st, "c_son").isEmpty(), "被回复的旧消息不应再次注入");
        List<Map<String, Object>> momSentAfterReply = service.sentMessagesFor(st, "c_mom");
        assertTrue(momSentAfterReply.stream().allMatch(m -> "replied".equals(m.get("status"))),
                "对方回复后，发送方记录中的原消息应标为已回复");
        assertEquals(2, service.sentMessagesFor(st, "c_son").size());
        List<Map<String, Object>> all = (List<Map<String, Object>>) st.getData().get(PrivateMessageService.KEY);
        assertEquals(4, all.size());

        // 妈妈第 3 回合再长篇回应被 AI-AI 线程上限拦截
        List<Map<String, Object>> third = service.sanitizeMessages(st, mom,
                List.of(Map.of("to", "儿子", "text", "再聊下去要没完没了了", "purpose", "smalltalk")));
        service.applyAgentOutputs(st, List.of(contribution(mom, third)), 3);
        all = (List<Map<String, Object>>) st.getData().get(PrivateMessageService.KEY);
        assertEquals(4, all.size(), "AI-AI 私聊达到 4 条后不再接受新消息");

        // 超过窗口后旧线程休眠，可在新窗口重新开启
        List<Map<String, Object>> later = service.sanitizeMessages(st, mom,
                List.of(Map.of("to", "儿子", "text", "过几天再谈这件事", "purpose", "question", "expectsReply", true)));
        service.applyAgentOutputs(st, List.of(contribution(mom, later)), 10);
        all = (List<Map<String, Object>>) st.getData().get(PrivateMessageService.KEY);
        assertEquals(5, all.size(), "AI-AI 线程在 6 回合窗口外可重新开启");
    }

    @Test
    @SuppressWarnings("unchecked")
    void playerReplyWorksAndUnansweredMessagesExpire() {
        List<Map<String, Object>> safe = service.sanitizeMessages(st, mom,
                List.of(Map.of("to", "沈砚", "text", "今晚能来仓库一趟吗？", "purpose", "question", "expectsReply", true)));
        service.applyAgentOutputs(st, List.of(contribution(mom, safe)), 1);
        assertTrue(service.publicPlayerState(st).get("privateMessages") instanceof List<?> pl && pl.size() == 1);
        List<Map<String, Object>> pInbox = service.pendingFor(st, "c_hero");
        assertEquals(1, pInbox.size());
        String mid = String.valueOf(pInbox.get(0).get("id"));

        // 玩家回复：目标角色下一回合能收到，且原消息标记 replied
        Map<String, Object> replied = service.applyPlayerReply(st, mid, "可以，十点到。");
        assertEquals(true, replied.get("replied"));
        assertTrue(service.pendingFor(st, "c_hero").isEmpty());
        List<Map<String, Object>> momInbox = service.pendingFor(st, "c_mom");
        assertEquals(1, momInbox.size());
        assertEquals("可以，十点到。", momInbox.get(0).get("text"));
        assertEquals("沈砚", momInbox.get(0).get("fromName"));
        assertThrows(IllegalArgumentException.class, () -> service.applyPlayerReply(st, mid, "重复回复"));
        assertThrows(IllegalArgumentException.class, () -> service.applyPlayerReply(st, "missing", "x"));

        // 发给主角的消息不因回合推进自动过期
        List<Map<String, Object>> more = service.sanitizeMessages(st, mom,
                List.of(Map.of("to", "沈砚", "text", "在吗？", "purpose", "info")));
        service.applyAgentOutputs(st, List.of(contribution(mom, more)), 2);
        assertEquals(1, service.pendingFor(st, "c_hero").size());
        service.applyAgentOutputs(st, List.of(), 4);
        assertEquals(1, service.pendingFor(st, "c_hero").size(), "发给主角的私聊不应自动过期");

        // 发给 AI 的未回复消息在跨回合后过期
        List<Map<String, Object>> toSon = service.sanitizeMessages(st, mom,
                List.of(Map.of("to", "儿子", "text", "看到消息回一声", "purpose", "question")));
        service.applyAgentOutputs(st, List.of(contribution(mom, toSon)), 2);
        assertEquals(1, service.pendingFor(st, "c_son").size());
        service.applyAgentOutputs(st, List.of(), 4);
        assertTrue(service.pendingFor(st, "c_son").isEmpty());
    }

    @Test
    @SuppressWarnings("unchecked")
    void playerCanStartPrivateChatWithoutRoundLimitsAndLeakIsRejected() {
        for (int i = 0; i < 6; i++) {
            Map<String, Object> sent = service.sendPlayerMessage(st, "妈妈", "第" + (i + 1) + "条私聊");
            assertEquals(true, sent.get("sent"));
        }
        List<Map<String, Object>> raw = (List<Map<String, Object>>) st.getData().get(PrivateMessageService.KEY);
        assertEquals(6, raw.size(), "玩家与角色私聊不应受 AI-AI 4 条线程上限限制");
        assertTrue(raw.stream().allMatch(m -> Boolean.TRUE.equals(m.get("playerChannel"))));
        assertEquals(6, raw.stream().filter(m -> "pending".equals(m.get("status"))).count());
        List<Map<String, Object>> momInbox = service.pendingFor(st, "c_mom");
        assertEquals(6, momInbox.size(), "玩家发起的多条私聊不应被 AI 收件箱 5 条上限截断");

        assertThrows(IllegalArgumentException.class, () -> service.sendPlayerMessage(st, "妈妈", "   "));
        assertThrows(IllegalArgumentException.class, () -> service.sendPlayerMessage(st, "沈砚", "自言自语"));
        assertThrows(IllegalArgumentException.class, () -> service.sendPlayerMessage(st, "不存在的人", "喂"));
        assertThrows(IllegalArgumentException.class, () -> service.sendPlayerMessage(st, "", "喂"));

        // 目标不知道的受限知识不能通过玩家私聊绕过
        when(knowledgeValidator.checkPromptLeak(any(), any(), any())).thenReturn(List.of("泄露未授权秘密"));
        assertThrows(IllegalArgumentException.class, () -> service.sendPlayerMessage(st, "妈妈", "这是不该被知道的秘密"));
        raw = (List<Map<String, Object>>) st.getData().get(PrivateMessageService.KEY);
        assertEquals(6, raw.size());

        // 玩家发起的私聊不会因跨回合未回复而自动过期（只有 AI-AI 消息会过期）
        service.applyAgentOutputs(st, List.of(), 10);
        assertEquals(6, service.pendingFor(st, "c_mom").size(), "玩家与角色私聊不应自动过期");
        List<Map<String, Object>> momSent = service.sentMessagesFor(st, "c_mom");
        assertTrue(momSent.isEmpty(), "玩家发出的私聊不应算作角色的发送记录");
    }

    @Test
    void playerReplyAlsoRejectsRestrictedKnowledge() {
        List<Map<String, Object>> safe = service.sanitizeMessages(st, mom,
                List.of(Map.of("to", "沈砚", "text", "今晚见", "purpose", "question")));
        service.applyAgentOutputs(st, List.of(contribution(mom, safe)), 1);
        String mid = String.valueOf(service.pendingFor(st, "c_hero").get(0).get("id"));
        when(knowledgeValidator.checkPromptLeak(any(), any(), any())).thenReturn(List.of("泄露未授权秘密"));
        assertThrows(IllegalArgumentException.class, () -> service.applyPlayerReply(st, mid, "我知道那个秘密"));
        assertEquals(1, service.pendingFor(st, "c_hero").size(), "被拒绝的回复不应消耗原消息");
    }

    @Test
    void privateTargetsOnlyIncludeKnownContactsAndRejectUncontactedPublicNpc() {
        List<Map<String, Object>> targets = service.privateTargetsForPlayer(st);
        List<String> names = targets.stream().map(m -> String.valueOf(m.get("name"))).toList();
        assertEquals(List.of("妈妈", "儿子"), names);
        assertFalse(names.contains("监狱的希特勒"), "未接触的公开 NPC 不应出现在私聊对象中");
        assertTrue(service.publicPlayerState(st).get("privateTargets") instanceof List<?> l && l.size() == 2);
        assertThrows(IllegalArgumentException.class, () -> service.sendPlayerMessage(st, "监狱的希特勒", "喂"));

        // 一旦与主角共同出现在事件中（见过/接触过），才成为可私聊对象
        when(eventActorRepo.findByActorId(hero.getId())).thenReturn(List.of(
                EventActor.builder().eventId("e1").actorId(hero.getId()).role(com.wanxiang.engine.entity.EventRole.ACTOR).build()));
        when(eventActorRepo.findByEventId("e1")).thenReturn(List.of(
                EventActor.builder().eventId("e1").actorId(hero.getId()).role(com.wanxiang.engine.entity.EventRole.ACTOR).build(),
                EventActor.builder().eventId("e1").actorId(locked.getId()).role(com.wanxiang.engine.entity.EventRole.WITNESS).build()));
        List<String> afterMeet = service.privateTargetsForPlayer(st).stream().map(m -> String.valueOf(m.get("name"))).toList();
        assertTrue(afterMeet.contains("监狱的希特勒"));
        assertEquals(true, service.sendPlayerMessage(st, "监狱的希特勒", "现在可以联系了").get("sent"));
    }

    @Test
    void privateTargetsExcludeDeadOrCapturedContacts() {
        Map<String, Object> status = new LinkedHashMap<>();
        status.put("妈妈", "dead");
        st.getData().put("npcStatus", status);
        List<String> names = service.privateTargetsForPlayer(st).stream().map(m -> String.valueOf(m.get("name"))).toList();
        assertEquals(List.of("儿子"), names);
    }

    @Test
    void privateTargetsIncludeSameRegionKnownNpcAndRemoteContact() {
        Actor local = Actor.builder().id("c_local").name("本地线人").kind(ActorKind.INDIVIDUAL).control(Control.AI)
                .data(new HashMap<>(Map.of("known", true, "role", "本地线人"))).build();
        Actor remote = Actor.builder().id("c_remote").name("远程支援").kind(ActorKind.INDIVIDUAL).control(Control.AI)
                .data(new HashMap<>(Map.of("known", true, "remote", true, "role", "远程支援"))).build();
        when(dir.findAll()).thenReturn(List.of(hero, mom, son, locked, local, remote));
        when(dir.find("c_local")).thenReturn(local);
        when(dir.find("c_remote")).thenReturn(remote);
        when(dir.isRemote(local)).thenReturn(false);
        when(dir.isRemote(remote)).thenReturn(true);
        when(actorLocationService.currentPlayerRegionId(any())).thenReturn("r_home");
        when(actorLocationService.effectiveRegionId(any(), any())).thenAnswer(inv -> {
            Actor a = inv.getArgument(1);
            if (a == null) return "";
            if ("c_local".equals(a.getId())) return "r_home";
            if ("c_locked".equals(a.getId())) return "r_prison";
            return "";
        });
        List<String> names = service.privateTargetsForPlayer(st).stream().map(m -> String.valueOf(m.get("name"))).toList();
        assertTrue(names.contains("本地线人"), "同地区的公开已知 NPC 应在私聊对象中");
        assertTrue(names.contains("远程支援"), "有远程联系手段的已知角色应在私聊对象中");
        assertFalse(names.contains("监狱的希特勒"), "不同地区且无联系手段的已知 NPC 不应出现");
    }

    @Test
    void playerPublicPrivateViewUsesKnownDisplayNameAndSanitizedText() {
        when(knowledgeService.displayNameFor("c_hero", mom)).thenReturn("红围巾女人");
        when(observerTextSanitizer.sanitizeForObserver(any(), any(), anyString()))
                .thenAnswer(inv -> ((String) inv.getArgument(2)).replace("真名", "化名"));
        List<Map<String, Object>> safe = service.sanitizeMessages(st, mom,
                List.of(Map.of("to", "沈砚", "text", "真名相关的私聊", "purpose", "info")));
        service.applyAgentOutputs(st, List.of(contribution(mom, safe)), 1);
        List<Map<String, Object>> inbox = service.pendingFor(st, "c_hero");
        assertEquals(1, inbox.size());
        assertEquals("妈妈", inbox.get(0).get("fromName"), "内部视图仍保留规范名");
        Map<String, Object> pub = service.publicPlayerState(st);
        List<Map<String, Object>> viewMsgs = (List<Map<String, Object>>) pub.get("privateMessages");
        assertEquals(1, viewMsgs.size());
        assertEquals("红围巾女人", viewMsgs.get(0).get("fromName"));
        assertEquals("化名相关的私聊", viewMsgs.get(0).get("text"));
    }
}
