package com.wanxiang.engine.service.state;

import com.wanxiang.engine.domain.chat.ChatMessage;
import com.wanxiang.engine.domain.chat.ChatRole;
import com.wanxiang.engine.domain.chat.ChatState;
import com.wanxiang.engine.domain.combat.CombatState;
import com.wanxiang.engine.domain.combat.CombatantState;
import com.wanxiang.engine.domain.combat.StatBlock;
import com.wanxiang.engine.domain.state.GameMode;
import com.wanxiang.engine.domain.state.GameSessionState;
import com.wanxiang.engine.domain.state.SaveState;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class SaveStateDataTest {

    @Test
    void readsScalarDefaultsAndStringNumbers() {
        SaveState empty = SaveState.builder().slot("slot1").data(new LinkedHashMap<>()).build();
        SaveStateData none = SaveStateData.of(empty);
        assertEquals(0, none.turnNo());
        assertEquals(0, none.nodeOrd());
        assertEquals("", none.activeArc());
        assertNull(none.ending());
        assertEquals("", none.scenarioName());
        assertEquals("", none.lastNarration());
        assertEquals("", none.lastScene());
        assertEquals("r_default", none.locationOrDefault("r_default"));
        assertTrue(none.facts().isEmpty());
        assertTrue(none.inventory().isEmpty());
        assertTrue(none.anchorNotices().isEmpty());
        assertTrue(none.scheduledNotices().isEmpty());
        assertTrue(none.threatNotices().isEmpty());
        assertTrue(none.reactionNotices().isEmpty());
        assertTrue(none.intentNotices().isEmpty());
        assertTrue(none.offscreenNotices().isEmpty());
        assertTrue(none.customPlayer().isEmpty());
        assertTrue(none.intents().isEmpty());
        assertTrue(none.pendingProposals().isEmpty());
        assertTrue(none.scheduledEvents().isEmpty());
        assertTrue(none.sideQuests().isEmpty());
        assertTrue(none.gates().isEmpty());
        assertTrue(none.privateMessages().isEmpty());
        assertTrue(none.actorGoals().isEmpty());
        assertTrue(none.eventReactionsFired().isEmpty());
        assertTrue(none.stallGuard().isEmpty());
        assertTrue(none.agendaProgress().isEmpty());
        assertEquals(GameMode.STORY, none.gameMode());
        assertTrue(none.playerVisibleData().isEmpty());

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("turnNo", "4");
        data.put("nodeOrd", 2);
        data.put("activeArc", "a_main");
        data.put("ending", "e1");
        data.put("scenarioName", "Scenario");
        data.put("location", "r_home");
        data.put("lastNarration", "Last line");
        data.put("lastScene", "fallback");
        SaveStateData view = SaveStateData.of(SaveState.builder().slot("slot1").data(data).build());
        assertEquals(4, view.turnNo());
        assertEquals(2, view.nodeOrd());
        assertEquals("a_main", view.activeArc());
        assertEquals("e1", view.ending());
        assertEquals("Scenario", view.scenarioName());
        assertEquals("r_home", view.location());
        assertEquals("r_home", view.locationOrDefault("r_default"));
        assertEquals("Last line", view.lastNarration());
        assertEquals("fallback", view.lastScene());
    }

    @Test
    @SuppressWarnings("unchecked")
    void returnsCopiesSoCallersCannotMutateSaveData() {
        Map<String, Object> flags = new LinkedHashMap<>();
        flags.put("a", true);
        Map<String, Object> inventoryRow = new LinkedHashMap<>();
        inventoryRow.put("name", "note");
        inventoryRow.put("count", 1);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("flags", flags);
        data.put("inventory", new ArrayList<>(List.of(inventoryRow)));
        data.put("facts", new ArrayList<>(List.of("fact-1")));
        data.put("recentTurns", new ArrayList<>(List.of(new LinkedHashMap<>(Map.of("input", "act")))));
        data.put("anchorNotices", new ArrayList<>(List.of("notice-1")));
        data.put("customPlayer", new LinkedHashMap<>(Map.of("mode", "new")));
        data.put("intents", new LinkedHashMap<>(Map.of("c_1", new LinkedHashMap<>(Map.of("goal", "g")))));
        data.put("pendingProposals", new LinkedHashMap<>(Map.of("p_1", new LinkedHashMap<>(Map.of("text", "t")))));
        data.put("scheduledEvents", new ArrayList<>(List.of(new LinkedHashMap<>(Map.of("event", "bell")))));
        data.put("sideQuests", new LinkedHashMap<>(Map.of("sq_1", new LinkedHashMap<>(Map.of("status", "active")))));
        data.put("gates", new LinkedHashMap<>(Map.of("g_1", new LinkedHashMap<>(Map.of("open", false)))));
        data.put("privateMessages", new ArrayList<>(List.of(new LinkedHashMap<>(Map.of("text", "hi")))));
        data.put("actorGoals", new LinkedHashMap<>(Map.of("c_1", new LinkedHashMap<>(Map.of("goal", "g")))));
        data.put("eventReactionsFired", new ArrayList<>(List.of("er_1")));
        data.put("stallGuard", new LinkedHashMap<>(Map.of("count", 1)));
        data.put("agendaProgress", new LinkedHashMap<>(Map.of("c_1", new LinkedHashMap<>(Map.of("step", 1)))));
        SaveState st = SaveState.builder().slot("slot1").data(data).build();
        SaveStateData view = SaveStateData.of(st);

        view.flags().put("b", true);
        view.inventory().get(0).put("count", 9);
        view.facts().add("fact-2");
        view.recentTurns().get(0).put("input", "changed");
        view.anchorNotices().add("notice-2");
        view.customPlayer().put("mode", "old");
        view.intents().put("c_2", Map.of("goal", "h"));
        view.pendingProposals().put("p_2", Map.of("text", "u"));
        view.scheduledEvents().get(0).put("event", "changed");
        view.sideQuests().put("sq_2", Map.of("status", "done"));
        view.gates().put("g_2", Map.of("open", true));
        view.privateMessages().get(0).put("text", "changed");
        view.actorGoals().put("c_2", Map.of("goal", "h"));
        view.eventReactionsFired().add("er_2");
        view.stallGuard().put("count", 9);
        view.agendaProgress().put("c_2", Map.of("step", 2));
        view.playerVisibleData().put("injected", true);

        assertFalse(view.flags().containsKey("b"));
        assertEquals(1, ((Number) view.inventory().get(0).get("count")).intValue());
        assertEquals(List.of("fact-1"), view.facts());
        assertEquals("act", view.recentTurns().get(0).get("input"));
        assertEquals(List.of("notice-1"), view.anchorNotices());
        assertEquals("new", view.customPlayer().get("mode"));
        assertFalse(view.intents().containsKey("c_2"));
        assertFalse(view.pendingProposals().containsKey("p_2"));
        assertEquals("bell", view.scheduledEvents().get(0).get("event"));
        assertTrue(view.sideQuests().containsKey("sq_1"));
        assertFalse(view.sideQuests().containsKey("sq_2"));
        assertTrue(view.gates().containsKey("g_1"));
        assertFalse(view.gates().containsKey("g_2"));
        assertEquals("hi", view.privateMessages().get(0).get("text"));
        assertTrue(view.actorGoals().containsKey("c_1"));
        assertFalse(view.actorGoals().containsKey("c_2"));
        assertEquals(List.of("er_1"), view.eventReactionsFired());
        assertEquals(1, view.stallGuard().get("count"));
        assertFalse(view.agendaProgress().containsKey("c_2"));
        assertFalse(st.getData().containsKey("injected"));
        assertEquals(Boolean.TRUE, ((Map<String, Object>) st.getData().get("flags")).get("a"));
    }

    @Test
    void writesTypedCollectionsAndClearsTurnNotices() {
        Map<String, Object> raw = new LinkedHashMap<>();
        raw.put("anchorNotices", List.of("a"));
        raw.put("scheduledNotices", List.of("b"));
        raw.put("threatNotices", List.of("c"));
        raw.put("intentNotices", List.of("d"));
        raw.put("reactionNotices", List.of("e"));
        raw.put("offscreenNotices", List.of("f"));
        raw.put("goalNotices", List.of("g"));
        SaveState st = SaveState.builder().slot("slot1").data(raw).build();
        SaveStateData data = SaveStateData.of(st);

        data.turnNo(3);
        data.nodeOrd(2);
        data.ending("e1");
        data.location("r_home");
        data.lastScene("scene");
        data.lastNarration("narration");
        data.lastOptions(List.of(new LinkedHashMap<>(Map.of("text", "option"))));
        data.recentTurns(List.of(new LinkedHashMap<>(Map.of("input", "act"))));
        data.lastFacts(List.of("fact"));
        data.facts(List.of("fact-1"));
        data.inventory(List.of(new LinkedHashMap<>(Map.of("name", "key", "count", 2))));
        data.flags(Map.of("solved", true));
        data.npcStatus(Map.of("c_1", "alive"));
        data.partyStatus(Map.of("c_1", Map.of("mode", "with")));
        data.anchorsFired(List.of("an_1"));
        data.visitedRegions(List.of("r_home", "r_parent"));
        data.clearTurnNotices();
        data.clearGoalNotices();

        assertEquals(3, data.turnNo());
        assertEquals(2, data.nodeOrd());
        assertEquals("e1", data.ending());
        assertEquals("r_home", data.location());
        assertEquals("scene", data.lastScene());
        assertEquals("narration", data.lastNarration());
        assertEquals(1, data.lastOptions().size());
        assertEquals(1, data.recentTurns().size());
        assertEquals(List.of("fact"), st.getData().get("lastFacts"));
        assertEquals(List.of("fact-1"), data.facts());
        assertEquals(2, data.inventory().get(0).get("count"));
        assertEquals(true, data.flags().get("solved"));
        assertEquals("alive", data.npcStatus().get("c_1"));
        assertEquals("with", ((Map<?, ?>) data.partyStatus().get("c_1")).get("mode"));
        assertEquals(List.of("an_1"), st.getData().get("anchorsFired"));
        assertEquals(List.of("r_home", "r_parent"), data.visitedRegions());
        for (String key : List.of("anchorNotices", "scheduledNotices", "threatNotices", "intentNotices",
                "reactionNotices", "offscreenNotices", "goalNotices")) {
            assertFalse(st.getData().containsKey(key), "应清理回合提示 key: " + key);
        }
        data.ending(null);
        assertNull(data.ending());
    }

    @Test
    void writesAdditionalTypedRuntimeCollections() {
        SaveStateData data = SaveStateData.of(SaveState.builder().slot("slot1").data(new LinkedHashMap<>()).build());
        data.scheduledEvents(List.of(new LinkedHashMap<>(Map.of("id", "se_1"))));
        data.scheduledNotices(List.of("sn_1"));
        data.anchorNotices(List.of("an_1"));
        data.anchorsFired(List.of("af_1"));
        data.threatProgress(Map.of("boss", Map.of("step", 1)));
        data.threatNotices(List.of("tn_1"));
        data.intents(Map.of("in_1", Map.of("status", "active")));
        data.intentNotices(List.of("in_1_done"));
        data.agendaProgress(Map.of("c_1", Map.of("step", 2)));
        data.offscreenNotices(List.of("on_1"));
        data.actorGoals(Map.of("c_1", List.of(Map.of("id", "goal_1"))));
        data.pendingProposals(Map.of("p_1", Map.of("status", "pending")));
        data.goalNotices(List.of("gn_1"));
        data.gates(Map.of("g_1", Map.of("status", "locked")));
        data.sideQuests(Map.of("sq_1", Map.of("status", "active")));
        data.sideQuestNotices(List.of("sqn_1"));
        data.actorLocations(Map.of("c_1", Map.of("regionId", "r_home")));
        data.party(List.of("c_1"));
        data.initialInventory(List.of(new LinkedHashMap<>(Map.of("name", "key"))));
        data.customPlayer(Map.of("mode", "new"));
        data.scenarioKey("demo");
        data.scenarioName("Demo");
        data.entry(Map.of("day", 1, "hour", 8, "minute", 0, "location", "r_entry"));
        data.anchors(List.of(Map.of("id", "an_1")));
        data.eventReactions(List.of(Map.of("id", "er_1")));
        data.initialBeliefs(List.of(new LinkedHashMap<>(Map.of("holderId", "c_1", "text", "belief"))));

        assertEquals("se_1", data.scheduledEvents().get(0).get("id"));
        assertEquals(List.of("sn_1"), data.scheduledNotices());
        assertEquals(List.of("an_1"), data.anchorNotices());
        assertEquals(List.of("af_1"), data.anchorsFired());
        assertEquals(1, ((Map<?, ?>) data.threatProgress().get("boss")).get("step"));
        assertEquals(List.of("tn_1"), data.threatNotices());
        assertEquals("active", ((Map<?, ?>) data.intents().get("in_1")).get("status"));
        assertEquals(List.of("in_1_done"), data.intentNotices());
        assertEquals(2, ((Map<?, ?>) data.agendaProgress().get("c_1")).get("step"));
        assertEquals(List.of("on_1"), data.offscreenNotices());
        assertEquals("goal_1", ((Map<?, ?>) ((java.util.List<?>) data.actorGoals().get("c_1")).get(0)).get("id"));
        assertEquals("pending", ((Map<?, ?>) data.pendingProposals().get("p_1")).get("status"));
        assertEquals(List.of("gn_1"), data.goalNotices());
        assertEquals("locked", ((Map<?, ?>) data.gates().get("g_1")).get("status"));
        assertEquals("active", ((Map<?, ?>) data.sideQuests().get("sq_1")).get("status"));
        assertEquals(List.of("sqn_1"), data.sideQuestNotices());
        assertEquals("r_home", ((Map<?, ?>) data.actorLocations().get("c_1")).get("regionId"));
        data.clearSideQuestNotices();
        assertTrue(data.sideQuestNotices().isEmpty());
        assertEquals(List.of("c_1"), data.party());
        assertEquals("key", data.initialInventory().get(0).get("name"));
        assertEquals("new", data.customPlayer().get("mode"));
        data.clearCustomPlayer();
        assertTrue(data.customPlayer().isEmpty());
        assertEquals("demo", data.scenarioKey());
        assertEquals("Demo", data.scenarioName());
        assertEquals("r_entry", data.entry().get("location"));
        assertEquals("an_1", ((Map<?, ?>) data.anchors().get(0)).get("id"));
        assertEquals("er_1", ((Map<?, ?>) data.eventReactions().get(0)).get("id"));
        assertEquals("belief", data.initialBeliefs().get(0).get("text"));
        assertTrue(data.hasParty());
        assertTrue(data.hasInitialInventory());
    }

    @Test
    void persistsGameSessionAndResetsToStory() {
        SaveState st = SaveState.builder().slot("slot1").data(new LinkedHashMap<>()).build();
        SaveStateData data = SaveStateData.of(st);
        assertEquals(GameSessionState.story(), data.gameSession());

        GameSessionState combat = GameSessionState.story().enterCombat("enc_1");
        data.gameSession(combat);
        assertEquals(GameMode.COMBAT, data.gameMode());
        assertEquals(combat, data.gameSession());
        assertEquals("enc_1", data.gameSession().activeLoopId());
        assertEquals(1L, data.gameSession().modeEpoch());
        assertEquals("COMBAT", st.getData().get("gameMode"));
        assertEquals("enc_1", st.getData().get("activeEncounterId"));

        GameSessionState chat = combat.finishCombat().enterChat("chat_1");
        data.gameSession(chat);
        assertEquals(GameMode.CHAT, data.gameMode());
        assertEquals("chat_1", data.gameSession().activeLoopId());
        assertEquals(3L, data.gameSession().modeEpoch());
        assertFalse(st.getData().containsKey("activeEncounterId"));
        assertEquals("chat_1", st.getData().get("activeChatId"));

        assertThrows(IllegalArgumentException.class, () -> new GameSessionState(GameMode.COMBAT, null, null, 1));
        assertThrows(IllegalArgumentException.class, () -> new GameSessionState(GameMode.STORY, "enc_1", null, 1));
        assertThrows(IllegalStateException.class, () -> GameSessionState.story().finishChat());
        assertThrows(IllegalStateException.class, () -> combat.enterChat("chat_x"));

        data.clearRuntimeStateForReset();
        assertEquals(GameMode.STORY, data.gameMode());
        assertEquals(GameSessionState.story(), data.gameSession());
        for (String key : List.of("gameMode", "modeEpoch", "activeEncounterId", "activeChatId")) {
            assertFalse(st.getData().containsKey(key), "reset 应清理会话模式 key: " + key);
        }

        st.getData().put("gameMode", "not-a-mode");
        assertEquals(GameMode.STORY, data.gameMode(), "非法模式值应回退为故事循环");
    }

    @Test
    void repairsInconsistentGameSessionOnRead() {
        Map<String, Object> raw = new LinkedHashMap<>();
        raw.put("gameMode", "COMBAT");
        SaveState st = SaveState.builder().slot("slot1").data(raw).build();
        SaveStateData data = SaveStateData.of(st);

        assertEquals(GameSessionState.story(), data.gameSession());
        assertFalse(st.getData().containsKey("gameMode"));
        assertFalse(st.getData().containsKey("activeEncounterId"));
        assertFalse(st.getData().containsKey("activeChatId"));

        raw.put("gameMode", "not-a-mode");
        raw.put("activeChatId", "stale_chat");
        assertEquals(GameSessionState.story(), data.gameSession());
        assertFalse(st.getData().containsKey("activeChatId"));

        raw.put("gameMode", "CHAT");
        raw.put("activeChatId", "chat_1");
        raw.put("activeEncounterId", "stale_enc");
        raw.put("modeEpoch", "bad-epoch");
        GameSessionState repairedChat = data.gameSession();
        assertEquals(GameMode.CHAT, repairedChat.mode());
        assertEquals("chat_1", repairedChat.activeLoopId());
        assertEquals(0L, repairedChat.modeEpoch());
        assertFalse(st.getData().containsKey("activeEncounterId"));
        assertFalse(st.getData().containsKey("modeEpoch"));

        raw.put("gameMode", "COMBAT");
        raw.put("activeEncounterId", "enc_1");
        raw.put("activeChatId", "stale_chat");
        raw.put("modeEpoch", -5);
        GameSessionState repairedCombat = data.gameSession();
        assertEquals(GameMode.COMBAT, repairedCombat.mode());
        assertEquals("enc_1", repairedCombat.activeLoopId());
        assertEquals(0L, repairedCombat.modeEpoch());
        assertFalse(st.getData().containsKey("activeChatId"));
        assertFalse(st.getData().containsKey("modeEpoch"));
    }

    @Test
    void persistsTypedCombatAndChatStateAndClearsOnReset() {
        SaveState st = SaveState.builder().slot("slot1").data(new LinkedHashMap<>()).build();
        SaveStateData data = SaveStateData.of(st);
        assertNull(data.combatState());
        assertNull(data.chatState());

        CombatState combat = new CombatState(
                "enc_1", 2, List.of("c_hero", "c_enemy"), 1,
                List.of(
                        new CombatantState("c_hero", "沈砚", "ally", 7, 10, List.of("wounded"),
                                new StatBlock(Map.of("magical", 5))),
                        new CombatantState("c_enemy", "敌人", "enemy", 0, 8, List.of())),
                15, 3L, List.of());
        data.combatState(combat);
        assertEquals(combat, data.combatState());
        assertEquals("enc_1", ((Map<?, ?>) st.getData().get("combatState")).get("encounterId"));

        ChatState chat = new ChatState(
                "chat_1", "c_ally", "阿岚", 3, 2,
                List.of(
                        new ChatMessage(1, ChatRole.PLAYER, "c_hero", "沈砚", "你还好吗？"),
                        new ChatMessage(2, ChatRole.CHARACTER, "c_ally", "阿岚", "我没事。")),
                "两人简短交谈。", List.of("阿岚知道暗号"), 2L);
        data.chatState(chat);
        assertEquals(chat, data.chatState());
        assertEquals("chat_1", ((Map<?, ?>) st.getData().get("chatState")).get("chatId"));

        assertThrows(IllegalArgumentException.class, () -> new CombatantState("c_1", "甲", "ally", 11, 10, List.of()));
        assertThrows(IllegalArgumentException.class, () -> new CombatState("enc_1", 1, List.of("c_1"), 2, List.of(), 0, 0L, List.of()));
        assertThrows(IllegalArgumentException.class, () -> new ChatState("", "c_1", "甲", 0, 0, List.of(), "", List.of(), 0L));

        st.getData().put("combatState", "broken");
        st.getData().put("chatState", new LinkedHashMap<>(Map.of("chatId", "")));
        assertNull(data.combatState());
        assertNull(data.chatState(), "损坏的会话状态在读路径返回 null，不阻断页面展示");

        data.combatState(combat);
        data.chatState(chat);
        data.clearRuntimeStateForReset();
        assertFalse(st.getData().containsKey("combatState"));
        assertFalse(st.getData().containsKey("chatState"));
    }

    @Test
    void resetHelpersClearOnlyDynamicStateAndKeepInitialBaseline() {
        Map<String, Object> dataMap = new LinkedHashMap<>();
        dataMap.put("entry", Map.of("day", 2, "hour", 9, "minute", 15, "location", "r_entry"));
        dataMap.put("initialInventory", List.of(Map.of("name", "watch", "count", 1)));
        dataMap.put("initialBeliefs", List.of(Map.of("holderId", "c_hero", "text", "a belief")));
        dataMap.put("activeArc", "a_main");
        dataMap.put("anchors", List.of(Map.of("id", "an_1")));
        dataMap.put("ending", "e1");
        dataMap.put("facts", List.of("fact-1"));
        dataMap.put("location", "r_home");
        dataMap.put("summary", "old summary");
        dataMap.put("sideQuests", Map.of("sq_1", Map.of("status", "active")));
        dataMap.put("secretClaims", List.of(Map.of("id", "claim_1")));
        SaveState st = SaveState.builder().slot("slot1").data(dataMap).build();
        SaveStateData data = SaveStateData.of(st);

        assertEquals(2, data.entryDay(1));
        assertEquals(9, data.entryHour(8));
        assertEquals(15, data.entryMinute(0));
        assertEquals("r_entry", data.entryLocation());
        assertTrue(data.hasInitialBeliefs());
        assertEquals("a belief", data.initialBeliefs().get(0).get("text"));
        assertEquals("old summary", data.summary());
        data.summary("new summary");
        assertEquals("new summary", data.summary());

        data.clearRuntimeStateForReset();
        for (String key : List.of("ending", "facts", "location", "summary", "sideQuests")) {
            assertFalse(st.getData().containsKey(key), "reset 应清理动态 key: " + key);
        }
        assertTrue(st.getData().containsKey("entry"));
        assertTrue(st.getData().containsKey("initialInventory"));
        assertTrue(st.getData().containsKey("initialBeliefs"));
        assertTrue(st.getData().containsKey("activeArc"));
        assertTrue(st.getData().containsKey("anchors"));
        assertTrue(st.getData().containsKey("secretClaims"), "secretClaims 属于 secret 域，由 SecretStateStore.clearAll 清理");
        assertFalse(SaveStateData.of(SaveState.builder().slot("slot2").data(new LinkedHashMap<>()).build()).hasInitialBeliefs());
    }

    @Test
    void playerVisibleDataContainsOnlyWhitelistedPresentKeysInOrder() {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("turnNo", 2);
        data.put("lastFacts", List.of("gm-only"));
        data.put("ending", "e2");
        data.put("inventory", List.of(Map.of("name", "key")));
        data.put("location", "r_home");
        data.put("threatProgress", Map.of("threat", Map.of("step", 1)));
        SaveStateData view = SaveStateData.of(SaveState.builder().slot("slot1").data(data).build());

        Map<String, Object> visible = view.playerVisibleData();
        assertEquals(List.of("turnNo", "ending", "inventory", "location"), new ArrayList<>(visible.keySet()));
        assertFalse(visible.containsKey("lastFacts"));
        assertFalse(visible.containsKey("threatProgress"));
    }
}
