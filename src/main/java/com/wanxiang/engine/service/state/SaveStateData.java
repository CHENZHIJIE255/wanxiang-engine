package com.wanxiang.engine.service.state;

import com.wanxiang.engine.domain.chat.ChatMessage;
import com.wanxiang.engine.domain.chat.ChatRole;
import com.wanxiang.engine.domain.chat.ChatState;
import com.wanxiang.engine.domain.combat.CombatState;
import com.wanxiang.engine.domain.combat.CombatantState;
import com.wanxiang.engine.domain.rules.CheckResult;
import com.wanxiang.engine.domain.state.GameMode;
import com.wanxiang.engine.domain.state.GameSessionState;
import com.wanxiang.engine.domain.state.RecentTurn;
import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.domain.state.TurnOption;
import lombok.extern.slf4j.Slf4j;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 存档动态 data 的类型化读取契约：
 * - 所有 key 收口在本类，调用方不再拼写字符串；
 * - 读取返回标量默认值或数据副本，避免外部无意修改存档 Map；
 * - 写接口在后续批次按需补齐，当前先作为只读视图。
 */
@Slf4j
public final class SaveStateData {

    private final SaveState state;
    private final Map<String, Object> snapshot;

    public SaveStateData(SaveState state) {
        if (state == null) throw new IllegalArgumentException("SaveState is required");
        this.state = state;
        this.snapshot = null;
    }

    private SaveStateData(Map<String, Object> snapshot) {
        this.state = null;
        this.snapshot = copyMap(snapshot);
    }

    public static SaveStateData of(SaveState state) {
        return new SaveStateData(state);
    }

    /** 只读视图用的独立 data 副本；写方法只影响该副本，不会回写实体。 */
    public static SaveStateData snapshot(Map<String, Object> data) {
        return new SaveStateData(data);
    }

    public int stateVersion() {
        return SaveStateSchema.versionOf(raw());
    }

    /** 将当前存档 data 校验并迁移到 SaveStateSchema.CURRENT_VERSION。 */
    public boolean normalize() {
        return snapshot != null ? SaveStateSchema.normalizeData(snapshot) : SaveStateSchema.normalize(state);
    }

    /** 当前活动循环；缺省或非法值回退为故事循环。 */
    public GameMode gameMode() {
        return gameSession().mode();
    }

    /**
     * 读取完整三循环会话状态；读路径对不一致数据做归一化并记录日志，避免损坏旧字段拖垮页面读取。
     * 提交入口仍通过 GameSessionState/TurnCommit 严格校验。
     */
    public GameSessionState gameSession() {
        Map<String, Object> data = raw();
        Object rawMode = data.get("gameMode");
        GameMode mode = parseGameMode(rawMode);
        boolean repaired = false;
        if (rawMode == null) {
            mode = GameMode.STORY;
        } else if (mode == null) {
            mode = GameMode.STORY;
            repaired = true;
        }
        String encounterId = nonBlankString(data.get("activeEncounterId"));
        String chatId = nonBlankString(data.get("activeChatId"));
        Long parsedEpoch = parseEpoch(data.get("modeEpoch"));
        long epoch = parsedEpoch == null ? 0 : parsedEpoch;
        if (parsedEpoch == null && data.get("modeEpoch") != null) repaired = true;
        switch (mode) {
            case STORY -> {
                if (encounterId != null || chatId != null) {
                    encounterId = null;
                    chatId = null;
                    repaired = true;
                }
            }
            case COMBAT -> {
                if (encounterId == null) {
                    mode = GameMode.STORY;
                    chatId = null;
                    repaired = true;
                } else if (chatId != null) {
                    chatId = null;
                    repaired = true;
                }
            }
            case CHAT -> {
                if (chatId == null) {
                    mode = GameMode.STORY;
                    encounterId = null;
                    repaired = true;
                } else if (encounterId != null) {
                    encounterId = null;
                    repaired = true;
                }
            }
        }
        GameSessionState session = new GameSessionState(mode, encounterId, chatId, epoch);
        if (repaired) {
            log.warn("归一化不一致的游戏会话状态：rawMode={}, normalized={}", rawMode, session);
            writeGameSession(session);
        }
        return session;
    }

    /** 写入完整三循环会话状态；默认 STORY 且 epoch=0 时清理冗余键。 */
    public void gameSession(GameSessionState session) {
        if (session == null) throw new IllegalArgumentException("Game session state is required");
        writeGameSession(session);
    }

    private void writeGameSession(GameSessionState session) {
        Map<String, Object> data = mutableRaw();
        if (session.mode() == GameMode.STORY) data.remove("gameMode");
        else data.put("gameMode", session.mode().name());
        if (session.activeEncounterId() == null) data.remove("activeEncounterId");
        else data.put("activeEncounterId", session.activeEncounterId());
        if (session.activeChatId() == null) data.remove("activeChatId");
        else data.put("activeChatId", session.activeChatId());
        if (session.modeEpoch() == 0) data.remove("modeEpoch");
        else data.put("modeEpoch", session.modeEpoch());
    }

    /** 当前战斗遭遇状态；不存在或损坏时返回 null（读路径不阻断页面展示）。 */
    public CombatState combatState() {
        Object rawState = raw().get("combatState");
        if (!(rawState instanceof Map<?, ?> map)) return null;
        try {
            return CombatState.fromMap(map);
        } catch (Exception e) {
            log.warn("忽略无效战斗状态：{}", e.getMessage());
            return null;
        }
    }

    public void combatState(CombatState state) {
        if (state == null) mutableRaw().remove("combatState");
        else mutableRaw().put("combatState", state.toMap());
    }

    /** 当前聊天会话状态；不存在或损坏时返回 null（读路径不阻断页面展示）。 */
    public ChatState chatState() {
        Object rawState = raw().get("chatState");
        if (!(rawState instanceof Map<?, ?> map)) return null;
        try {
            return ChatState.fromMap(map);
        } catch (Exception e) {
            log.warn("忽略无效聊天状态：{}", e.getMessage());
            return null;
        }
    }

    public void chatState(ChatState state) {
        if (state == null) mutableRaw().remove("chatState");
        else mutableRaw().put("chatState", state.toMap());
    }

    /** 最近检定日志；随存档/快照回滚，读路径跳过损坏条目。 */
    public List<CheckResult> checkLog() {
        Object rawLog = raw().get("checkLog");
        if (!(rawLog instanceof List<?> list)) return new ArrayList<>();
        List<CheckResult> out = new ArrayList<>();
        for (Object item : list) {
            if (!(item instanceof Map<?, ?> map)) continue;
            try {
                CheckResult result = CheckResult.fromMap(map);
                if (result != null) out.add(result);
            } catch (Exception e) {
                log.warn("忽略损坏的检定日志条目：{}", e.getMessage());
            }
        }
        return out;
    }

    public void checkLog(List<CheckResult> results) {
        List<Map<String, Object>> stored = new ArrayList<>();
        if (results != null) {
            for (CheckResult result : results) if (result != null) stored.add(result.toMap());
        }
        mutableRaw().put("checkLog", stored);
    }

    private static GameMode parseGameMode(Object value) {
        if (value == null) return null;
        try {
            return GameMode.valueOf(String.valueOf(value).trim().toUpperCase(Locale.ROOT));
        } catch (Exception e) {
            return null;
        }
    }

    private static Long parseEpoch(Object value) {
        if (value == null) return 0L;
        long parsed;
        if (value instanceof Number n) parsed = n.longValue();
        else {
            try {
                parsed = Long.parseLong(String.valueOf(value).trim());
            } catch (Exception e) {
                return null;
            }
        }
        return parsed < 0 ? null : parsed;
    }

    public int turnNo() {
        return num(raw().get("turnNo"), 0);
    }

    public int nodeOrd() {
        return num(raw().get("nodeOrd"), 0);
    }

    public String activeArc() {
        return string(raw().get("activeArc"));
    }

    /** 未结束时返回 null；空字符串按原值返回。 */
    public String ending() {
        Object v = raw().get("ending");
        return v == null ? null : String.valueOf(v);
    }

    public String scenarioName() {
        return string(raw().get("scenarioName"));
    }

    public String scenarioKey() {
        return string(raw().get("scenarioKey"));
    }

    public String location() {
        Object v = raw().get("location");
        return v == null ? null : String.valueOf(v);
    }

    public String locationOrDefault(String fallback) {
        Object v = raw().get("location");
        return v == null ? fallback : String.valueOf(v);
    }

    public String lastNarration() {
        Object v = raw().get("lastNarration");
        return v instanceof String s ? s : "";
    }

    public String lastScene() {
        Object v = raw().get("lastScene");
        return v == null ? "" : String.valueOf(v);
    }

    public String lastSceneOr(String fallback) {
        Object v = raw().get("lastScene");
        return v == null ? fallback : String.valueOf(v);
    }

    public List<String> facts() {
        return stringList(raw().get("facts"));
    }

    public List<String> party() {
        return stringList(raw().get("party"));
    }

    public boolean hasParty() {
        return raw().containsKey("party");
    }

    public boolean hasPartyStatus() {
        return raw().get("partyStatus") instanceof Map<?, ?>;
    }

    public boolean hasInitialInventory() {
        return raw().get("initialInventory") instanceof List<?>;
    }

    public List<Object> anchors() {
        return objectList(raw().get("anchors"));
    }

    public List<Object> eventReactions() {
        return objectList(raw().get("eventReactions"));
    }

    public List<String> visitedRegions() {
        return stringList(raw().get("visitedRegions"));
    }

    public List<Map<String, Object>> inventory() {
        return mapList(raw().get("inventory"));
    }

    public List<Map<String, Object>> initialInventory() {
        return mapList(raw().get("initialInventory"));
    }

    public List<Map<String, Object>> initialBeliefs() {
        return mapList(raw().get("initialBeliefs"));
    }

    public boolean hasInitialBeliefs() {
        return raw().containsKey("initialBeliefs");
    }

    public String summary() {
        Object v = raw().get("summary");
        return v == null ? "" : String.valueOf(v);
    }

    public List<Map<String, Object>> recentTurns() {
        return mapList(raw().get("recentTurns"));
    }

    /** typed 最近回合历史读取（新代码使用，避免直接接触 raw Map）。 */
    public List<RecentTurn> recentTurnEntries() {
        List<RecentTurn> out = new ArrayList<>();
        for (Map<String, Object> row : mapList(raw().get("recentTurns"))) {
            List<TurnOption> options = new ArrayList<>();
            Object rawOptions = row.get("options");
            if (rawOptions instanceof List<?> list) {
                for (Object item : list) {
                    if (item instanceof Map<?, ?> m) {
                        options.add(new TurnOption(
                                m.get("kind") == null ? "" : String.valueOf(m.get("kind")),
                                m.get("text") == null ? "" : String.valueOf(m.get("text"))));
                    }
                }
            }
            Object ending = row.get("ending");
            out.add(new RecentTurn(
                    num(row.get("turnNo"), 0),
                    num(row.get("day"), 1),
                    num(row.get("hour"), 0),
                    num(row.get("minute"), 0),
                    string(row.get("input")),
                    string(row.get("narration")),
                    options,
                    ending == null ? null : String.valueOf(ending)));
        }
        return out;
    }

    public void recentTurnEntries(List<RecentTurn> turns) {
        List<Map<String, Object>> rows = new ArrayList<>();
        if (turns != null) {
            for (RecentTurn turn : turns) {
                if (turn == null) continue;
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("turnNo", turn.turnNo());
                row.put("day", turn.day());
                row.put("hour", turn.hour());
                row.put("minute", turn.minute());
                row.put("input", turn.input());
                row.put("narration", turn.narration());
                List<Map<String, Object>> options = new ArrayList<>();
                for (TurnOption option : turn.options()) {
                    Map<String, Object> item = new LinkedHashMap<>();
                    item.put("kind", option.kind());
                    item.put("text", option.text());
                    options.add(item);
                }
                row.put("options", options);
                row.put("ending", turn.ending());
                rows.add(row);
            }
        }
        mutableRaw().put("recentTurns", rows);
    }

    public void appendRecentTurn(RecentTurn turn, int maxTurns) {
        if (turn == null) throw new IllegalArgumentException("Recent turn is required");
        List<RecentTurn> list = new ArrayList<>(recentTurnEntries());
        list.add(turn);
        int limit = Math.max(1, maxTurns);
        while (list.size() > limit) list.remove(0);
        recentTurnEntries(list);
    }

    /** typed 上一回合选项读取（旧 API 仍可用 lastOptions() Map 形式）。 */
    public List<TurnOption> lastTurnOptions() {
        List<TurnOption> out = new ArrayList<>();
        for (Map<String, Object> row : lastOptions()) {
            out.add(new TurnOption(string(row.get("kind")), string(row.get("text"))));
        }
        return out;
    }

    public void lastTurnOptions(List<TurnOption> options) {
        List<Map<String, Object>> rows = new ArrayList<>();
        if (options != null) {
            for (TurnOption option : options) {
                if (option == null) continue;
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("kind", option.kind());
                row.put("text", option.text());
                rows.add(row);
            }
        }
        mutableRaw().put("lastOptions", rows);
    }

    public List<Map<String, Object>> lastFacts() {
        return mapList(raw().get("lastFacts"));
    }

    public List<Map<String, Object>> lastOptions() {
        return mapList(raw().get("lastOptions"));
    }

    public Map<String, Object> flags() {
        return map(raw().get("flags"));
    }

    public Map<String, Object> npcStatus() {
        return map(raw().get("npcStatus"));
    }

    /** 单个角色 NPC 状态（captured/dead/left/free），无记录返回空串；新代码避免直接操作 npcStatus Map。 */
    public String npcStatusOf(String actorName) {
        if (actorName == null || actorName.isBlank()) return "";
        Object value = npcStatus().get(actorName);
        return value == null ? "" : String.valueOf(value).trim();
    }

    public Map<String, Object> partyStatus() {
        return map(raw().get("partyStatus"));
    }

    public Map<String, Object> threatProgress() {
        return map(raw().get("threatProgress"));
    }

    public List<String> anchorNotices() {
        return stringList(raw().get("anchorNotices"));
    }

    public List<String> anchorsFired() {
        return stringList(raw().get("anchorsFired"));
    }

    public List<String> scheduledNotices() {
        return stringList(raw().get("scheduledNotices"));
    }

    public List<String> threatNotices() {
        return stringList(raw().get("threatNotices"));
    }

    public List<String> reactionNotices() {
        return stringList(raw().get("reactionNotices"));
    }

    public List<String> intentNotices() {
        return stringList(raw().get("intentNotices"));
    }

    public List<String> offscreenNotices() {
        return stringList(raw().get("offscreenNotices"));
    }

    public Map<String, Object> customPlayer() {
        return map(raw().get("customPlayer"));
    }

    public Map<String, Object> intents() {
        return map(raw().get("intents"));
    }

    public Map<String, Object> actorLocations() {
        return map(raw().get("actorLocations"));
    }

    public Map<String, Object> agendaProgress() {
        return map(raw().get("agendaProgress"));
    }

    public Map<String, Object> pendingProposals() {
        return map(raw().get("pendingProposals"));
    }

    public List<String> goalNotices() {
        return stringList(raw().get("goalNotices"));
    }

    public List<String> sideQuestNotices() {
        return stringList(raw().get("sideQuestNotices"));
    }

    public List<Map<String, Object>> scheduledEvents() {
        return mapList(raw().get("scheduledEvents"));
    }

    public Map<String, Object> sideQuests() {
        return map(raw().get("sideQuests"));
    }

    public Map<String, Object> gates() {
        return map(raw().get("gates"));
    }

    public List<Map<String, Object>> privateMessages() {
        return mapList(raw().get("privateMessages"));
    }

    public Map<String, Object> actorGoals() {
        return map(raw().get("actorGoals"));
    }

    public List<String> eventReactionsFired() {
        return stringList(raw().get("eventReactionsFired"));
    }

    public Map<String, Object> stallGuard() {
        return map(raw().get("stallGuard"));
    }

    public Map<String, Object> entry() {
        return map(raw().get("entry"));
    }

    public int entryDay(int fallback) {
        return num(entry().get("day"), fallback);
    }

    public int entryHour(int fallback) {
        return num(entry().get("hour"), fallback);
    }

    public int entryMinute(int fallback) {
        return num(entry().get("minute"), fallback);
    }

    public String entryLocation() {
        Object value = entry().get("location");
        return value == null ? null : String.valueOf(value);
    }

    // ================= 写入 / 清理 =================

    public void turnNo(int value) {
        mutableRaw().put("turnNo", value);
    }

    public void nodeOrd(int value) {
        mutableRaw().put("nodeOrd", value);
    }

    public void scenarioKey(String value) {
        mutableRaw().put("scenarioKey", value);
    }

    public void scenarioName(String value) {
        mutableRaw().put("scenarioName", value);
    }

    public void entry(Map<String, Object> entry) {
        mutableRaw().put("entry", map(entry));
    }

    public void anchors(List<?> anchors) {
        mutableRaw().put("anchors", objectList(anchors));
    }

    public void eventReactions(List<?> reactions) {
        mutableRaw().put("eventReactions", objectList(reactions));
    }

    public void initialBeliefs(List<Map<String, Object>> beliefs) {
        mutableRaw().put("initialBeliefs", copyMapList(beliefs));
    }

    /** 传 null 等价于清除结局。 */
    public void ending(String value) {
        if (value == null) mutableRaw().remove("ending");
        else mutableRaw().put("ending", value);
    }

    public void location(String value) {
        if (value == null) mutableRaw().remove("location");
        else mutableRaw().put("location", value);
    }

    public void lastScene(String value) {
        mutableRaw().put("lastScene", value == null ? "" : value);
    }

    public void lastNarration(String value) {
        mutableRaw().put("lastNarration", value == null ? "" : value);
    }

    public void lastOptions(List<Map<String, Object>> options) {
        mutableRaw().put("lastOptions", copyMapList(options));
    }

    public void recentTurns(List<Map<String, Object>> turns) {
        mutableRaw().put("recentTurns", copyMapList(turns));
    }

    public void lastFacts(List<?> facts) {
        mutableRaw().put("lastFacts", facts == null ? new ArrayList<>() : new ArrayList<>(facts));
    }

    public void facts(List<String> facts) {
        mutableRaw().put("facts", copyStringList(facts));
    }

    public void inventory(List<Map<String, Object>> inventory) {
        mutableRaw().put("inventory", copyMapList(inventory));
    }

    public void initialInventory(List<Map<String, Object>> inventory) {
        mutableRaw().put("initialInventory", copyMapList(inventory));
    }

    public void party(Collection<String> party) {
        mutableRaw().put("party", copyStringList(party));
    }

    public void customPlayer(Map<String, Object> customPlayer) {
        mutableRaw().put("customPlayer", map(customPlayer));
    }

    public void clearCustomPlayer() {
        mutableRaw().remove("customPlayer");
    }

    public void flags(Map<String, Object> flags) {
        mutableRaw().put("flags", map(flags));
    }

    public void npcStatus(Map<String, Object> status) {
        mutableRaw().put("npcStatus", map(status));
    }

    public void partyStatus(Map<String, Object> status) {
        mutableRaw().put("partyStatus", map(status));
    }

    public void reactionNotices(List<String> notices) {
        mutableRaw().put("reactionNotices", copyStringList(notices));
    }

    public void eventReactionsFired(Collection<String> fired) {
        mutableRaw().put("eventReactionsFired", copyStringList(fired));
    }

    public void stallGuard(Map<String, Object> guard) {
        mutableRaw().put("stallGuard", map(guard));
    }

    public void pendingProposals(Map<String, Object> proposals) {
        mutableRaw().put("pendingProposals", map(proposals));
    }

    public void actorGoals(Map<String, Object> goals) {
        mutableRaw().put("actorGoals", map(goals));
    }

    public void goalNotices(List<String> notices) {
        mutableRaw().put("goalNotices", copyStringList(notices));
    }

    public void privateMessages(List<Map<String, Object>> messages) {
        mutableRaw().put("privateMessages", copyMapList(messages));
    }

    public void sideQuests(Map<String, Object> quests) {
        mutableRaw().put("sideQuests", map(quests));
    }

    public void gates(Map<String, Object> gates) {
        mutableRaw().put("gates", map(gates));
    }

    public void sideQuestNotices(List<String> notices) {
        mutableRaw().put("sideQuestNotices", copyStringList(notices));
    }

    public void clearSideQuestNotices() {
        mutableRaw().remove("sideQuestNotices");
    }

    public void actorLocations(Map<String, Object> locations) {
        mutableRaw().put("actorLocations", map(locations));
    }

    public void anchorNotices(List<String> notices) {
        mutableRaw().put("anchorNotices", copyStringList(notices));
    }

    public void scheduledNotices(List<String> notices) {
        mutableRaw().put("scheduledNotices", copyStringList(notices));
    }

    public void threatNotices(List<String> notices) {
        mutableRaw().put("threatNotices", copyStringList(notices));
    }

    public void intentNotices(List<String> notices) {
        mutableRaw().put("intentNotices", copyStringList(notices));
    }

    public void offscreenNotices(List<String> notices) {
        mutableRaw().put("offscreenNotices", copyStringList(notices));
    }

    public void scheduledEvents(List<Map<String, Object>> events) {
        mutableRaw().put("scheduledEvents", copyMapList(events));
    }

    public void threatProgress(Map<String, Object> progress) {
        mutableRaw().put("threatProgress", map(progress));
    }

    public void intents(Map<String, Object> intents) {
        mutableRaw().put("intents", map(intents));
    }

    public void agendaProgress(Map<String, Object> progress) {
        mutableRaw().put("agendaProgress", map(progress));
    }

    public void anchorsFired(List<String> anchors) {
        mutableRaw().put("anchorsFired", copyStringList(anchors));
    }

    public void visitedRegions(Collection<String> regions) {
        mutableRaw().put("visitedRegions", copyStringList(regions));
    }

    /** 清理回合级提示；事实阶段与落库阶段共用同一组 key。 */
    public void clearTurnNotices() {
        Map<String, Object> data = mutableRaw();
        data.remove("anchorNotices");
        data.remove("scheduledNotices");
        data.remove("threatNotices");
        data.remove("intentNotices");
        data.remove("reactionNotices");
        data.remove("offscreenNotices");
    }

    public void clearGoalNotices() {
        mutableRaw().remove("goalNotices");
    }

    public void clearScheduledState() {
        Map<String, Object> data = mutableRaw();
        data.remove("scheduledEvents");
        data.remove("scheduledNotices");
        data.remove("anchorsFired");
        data.remove("anchorNotices");
    }

    public void summary(String value) {
        if (value == null) mutableRaw().remove("summary");
        else mutableRaw().put("summary", value);
    }

    /**
     * reset / 重开本局时清理的通用回合动态状态；秘密领域 key（secretExposures/secretKnowledgeLog/secretClaims）
     * 由 SecretStateStore.clearAll 负责清理。
     */
    public void clearRuntimeStateForReset() {
        Map<String, Object> data = mutableRaw();
        for (String key : List.of(
                "gameMode", "modeEpoch", "activeEncounterId", "activeChatId",
                "combatState", "chatState", "checkLog",
                "scheduledEvents", "scheduledNotices",
                "ending", "lastScene", "lastNarration", "lastOptions", "recentTurns", "location",
                "npcStatus", "anchorNotices", "facts", "threatProgress", "threatNotices", "summary",
                "partyStatus", "lastFacts", "intents", "intentNotices", "actorLocations",
                "sideQuests", "gates", "sideQuestNotices", "actorGoals", "pendingProposals", "goalNotices",
                "privateMessages", "stallGuard", "reactionNotices", "eventReactionsFired",
                "agendaProgress", "offscreenNotices")) {
            data.remove(key);
        }
    }

    /**
     * 玩家公开状态白名单：只暴露当前存档里实际存在的玩家可见字段，
     * 不包含 lastFacts/initialBeliefs/threatProgress 等 GM 内部状态。
     */
    public Map<String, Object> playerVisibleData() {
        Map<String, Object> src = raw();
        Map<String, Object> visible = new LinkedHashMap<>();
        if (src.containsKey("turnNo")) visible.put("turnNo", turnNo());
        if (src.containsKey("nodeOrd")) visible.put("nodeOrd", nodeOrd());
        if (src.containsKey("ending")) visible.put("ending", src.get("ending"));
        if (src.containsKey("inventory")) visible.put("inventory", inventory());
        if (src.containsKey("npcStatus")) visible.put("npcStatus", npcStatus());
        if (src.containsKey("location")) visible.put("location", src.get("location"));
        if (src.containsKey("partyStatus")) visible.put("partyStatus", partyStatus());
        return visible;
    }

    private Map<String, Object> raw() {
        if (snapshot != null) return snapshot;
        Map<String, Object> data = state.getData();
        return data == null ? Map.of() : data;
    }

    private Map<String, Object> mutableRaw() {
        if (snapshot != null) return snapshot;
        Map<String, Object> data = state.getData();
        if (data == null) {
            data = new LinkedHashMap<>();
            state.setData(data);
        }
        return data;
    }

    private static String string(Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    private static String nonBlankString(Object value) {
        if (value == null) return null;
        String text = String.valueOf(value).trim();
        return text.isEmpty() ? null : text;
    }

    private static int num(Object value, int def) {
        if (value instanceof Number n) return n.intValue();
        if (value != null) {
            try {
                return Integer.parseInt(String.valueOf(value).trim());
            } catch (Exception ignored) {
                // 非数字字符串使用默认值
            }
        }
        return def;
    }

    private static List<String> stringList(Object raw) {
        if (!(raw instanceof List<?> list)) return new ArrayList<>();
        List<String> out = new ArrayList<>(list.size());
        for (Object o : list) if (o != null) out.add(String.valueOf(o));
        return out;
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> mapList(Object raw) {
        if (!(raw instanceof List<?> list)) return new ArrayList<>();
        List<Map<String, Object>> out = new ArrayList<>();
        for (Object o : list) {
            if (o instanceof Map<?, ?> m) out.add(new LinkedHashMap<>((Map<String, Object>) m));
        }
        return out;
    }

    private static List<Object> objectList(Object raw) {
        if (!(raw instanceof List<?> list)) return new ArrayList<>();
        return new ArrayList<>(list);
    }

    private static List<Map<String, Object>> copyMapList(List<Map<String, Object>> list) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (list == null) return out;
        for (Map<String, Object> row : list) {
            if (row != null) out.add(new LinkedHashMap<>(row));
        }
        return out;
    }

    private static List<String> copyStringList(Collection<String> values) {
        List<String> out = new ArrayList<>();
        if (values == null) return out;
        for (String value : values) if (value != null) out.add(value);
        return out;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> map(Object raw) {
        if (!(raw instanceof Map<?, ?> m)) return new LinkedHashMap<>();
        return new LinkedHashMap<>((Map<String, Object>) m);
    }

    private static Map<String, Object> copyMap(Map<?, ?> source) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (source == null) return out;
        for (Map.Entry<?, ?> e : source.entrySet()) out.put(String.valueOf(e.getKey()), copyValue(e.getValue()));
        return out;
    }

    private static Object copyValue(Object value) {
        if (value instanceof Map<?, ?> m) return copyMap(m);
        if (value instanceof List<?> list) {
            List<Object> out = new ArrayList<>(list.size());
            for (Object o : list) out.add(copyValue(o));
            return out;
        }
        return value;
    }
}
