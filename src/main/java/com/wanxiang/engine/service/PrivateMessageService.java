package com.wanxiang.engine.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanxiang.engine.entity.Actor;
import com.wanxiang.engine.entity.ActorKind;
import com.wanxiang.engine.entity.Control;
import com.wanxiang.engine.entity.EventActor;
import com.wanxiang.engine.entity.SaveState;
import com.wanxiang.engine.repo.EventActorRepo;
import com.wanxiang.engine.service.character.CharacterAgentService;
import com.wanxiang.engine.service.knowledge.KnowledgeService;
import com.wanxiang.engine.service.knowledge.KnowledgeValidator;
import com.wanxiang.engine.service.knowledge.ObserverTextSanitizer;
import com.wanxiang.engine.service.prompt.PromptLabels;
import com.wanxiang.engine.service.read.ActorReader;
import com.wanxiang.engine.service.read.ActorView;
import com.wanxiang.engine.service.state.SaveStateData;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 私聊频道（异步消息）：
 * - AI 角色可在角色 Agent 输出 `private_messages` 发给其他角色（或主角），下一回合注入收件人角色上下文；
 * - 只对收发双方可见，不进入公开 facts/narrative；不改变世界状态（目标/关系仍走各自的结构化机制）；
 * - AI-AI 线程最多 4 条 AI 消息（约 2 轮），待处理消息 1 回合后过期；每角色每回合最多 2 条；每收件箱最多 5 条 pending；
 * - 玩家回复通过接口发送，下一回合由目标角色 Agent 收到；玩家私聊不做硬性轮数限制（仅长度限制）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PrivateMessageService {

    public static final String KEY = "privateMessages";
    public static final int MAX_PER_ACTOR_TURN = 2;
    public static final int MAX_INBOX_PENDING = 5;
    public static final int MAX_AI_THREAD_MESSAGES = 4;
    public static final int AI_THREAD_WINDOW_TURNS = 6;
    public static final int MAX_AI_TEXT_LEN = 200;
    public static final int MAX_PLAYER_TEXT_LEN = 800;

    private static final String ID_CHARS = "abcdefghijklmnopqrstuvwxyz0123456789";
    private static final Set<String> PURPOSES = Set.of("proposal", "question", "info", "smalltalk", "ack");

    private final ObjectMapper om;
    private final ActorReader actorReader;
    private final KnowledgeValidator knowledgeValidator;
    private final EventActorRepo eventActorRepo;
    private final ActorLocationService actorLocationService;
    private final KnowledgeService knowledgeService;
    private final ObserverTextSanitizer observerTextSanitizer;

    // ================= 角色 Agent 输出校验 / 落库 =================

    public List<Map<String, Object>> sanitizeMessages(SaveState st, Actor actor, List<Map<String, Object>> raw) {
        return sanitizeMessages(st, actor == null ? null : actor.getId(), actor == null ? null : actor.getName(), raw);
    }

    public List<Map<String, Object>> sanitizeMessagesView(SaveState st, ActorView actor, List<Map<String, Object>> raw) {
        return sanitizeMessages(st, actor == null ? null : actor.id(), actor == null ? null : actor.name(), raw);
    }

    private List<Map<String, Object>> sanitizeMessages(SaveState st, String actorId, String actorName,
                                                       List<Map<String, Object>> raw) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (st == null || actorId == null || actorName == null || raw == null || raw.isEmpty()) return out;
        Map<String, Object> status = SaveStateData.of(st).npcStatus();
        for (Map<String, Object> m : raw) {
            if (m == null || out.size() >= MAX_PER_ACTOR_TURN) continue;
            String targetRaw = limit(str(m.get("to") == null ? m.get("target") : m.get("to")), 80);
            if (targetRaw.isBlank()) continue;
            ActorView target = actorReader.find(targetRaw).orElse(null);
            if (target == null || target.kind() != ActorKind.INDIVIDUAL) {
                log.info(PromptLabels.get("private_message.001"), actorName, targetRaw);
                continue;
            }
            if (target.id().equals(actorId)) continue;
            String targetStatus = str(status.get(target.name()));
            if ("dead".equals(targetStatus) || "captured".equals(targetStatus) || "left".equals(targetStatus)) continue;
            String text = limit(str(m.get("text")), MAX_AI_TEXT_LEN);
            if (text.isBlank()) continue;
            String purpose = str(m.get("purpose")).toLowerCase(Locale.ROOT);
            if (!PURPOSES.contains(purpose)) purpose = "info";
            boolean expectsReply;
            if (m.containsKey("expectsReply")) expectsReply = toBool(m.get("expectsReply"));
            else expectsReply = !("ack".equals(purpose) || "info".equals(purpose) && text.length() <= 12);
            if ("smalltalk".equals(purpose) || "ack".equals(purpose)) expectsReply = false;
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("targetId", target.id());
            row.put("targetName", target.name());
            row.put("text", text);
            row.put("purpose", purpose);
            row.put("expectsReply", expectsReply);
            out.add(row);
        }
        return out;
    }

    public void applyAgentOutputs(SaveState st, List<CharacterAgentService.AgentContribution> contributions, int turn) {
        if (st == null) return;
        List<Map<String, Object>> messages = messageList(st, true);
        // AI 收件人的 pending 若跨回合仍未回复则过期，避免反复注入；发给主角的私聊不自动过期
        for (Map<String, Object> m : messages) {
            if (!"pending".equals(str(m.get("status")))) continue;
            // 玩家与角色之间的私聊（含玩家发起与玩家回复）不自动过期；仅 AI-AI 未回复消息会过期
            if (Boolean.TRUE.equals(m.get("playerChannel"))) continue;
            ActorView recipient = actorReader.find(str(m.get("toId"))).orElse(null);
            if (recipient != null && recipient.control() == Control.PLAYER) continue;
            int created = StateData.num(m.get("turn"), turn);
            if (created < turn - 1) m.put("status", "expired");
        }
        if (contributions == null || contributions.isEmpty()) {
            trimMessages(st, messages);
            return;
        }
        for (CharacterAgentService.AgentContribution c : contributions) {
            if (c == null || c.privateMessages() == null || c.privateMessages().isEmpty()) continue;
            ActorView from = actorReader.find(c.actorId()).orElse(null);
            if (from == null) continue;
            int added = 0;
            for (Map<String, Object> raw : c.privateMessages()) {
                if (raw == null || added >= MAX_PER_ACTOR_TURN) continue;
                String toId = str(raw.get("targetId"));
                String toName = str(raw.get("targetName"));
                String text = str(raw.get("text"));
                if (toId.isBlank() || text.isBlank()) continue;
                ActorView to = actorReader.find(toId).orElse(null);
                if (to == null) continue;
                String channelId = channelId(from.id(), to.id());
                if (isAiOnlyChannel(from, to) && aiMessageCount(messages, channelId, turn) >= MAX_AI_THREAD_MESSAGES) {
                    log.info(PromptLabels.get("private_message.002"), channelId, from.name(), to.name());
                    continue;
                }
                // 收件箱上限只约束 AI 收件人；主角与角色之间的私聊不做轮数/收件箱上限
                if (to.control() != Control.PLAYER && pendingInboxCount(messages, toId) >= MAX_INBOX_PENDING) {
                    log.info(PromptLabels.get("private_message.003"), from.name(), to.name());
                    continue;
                }
                // 收件人之前发给发送者的 pending 视为已被回复
                for (Map<String, Object> old : messages) {
                    if ("pending".equals(str(old.get("status"))) && toId.equals(str(old.get("fromId")))
                            && from.id().equals(str(old.get("toId"))) && channelId.equals(str(old.get("channelId")))) {
                        old.put("status", "replied");
                        old.put("repliedTurn", turn);
                    }
                }
                Map<String, Object> msg = new LinkedHashMap<>();
                msg.put("id", "pmsg_" + randomSuffix());
                msg.put("channelId", channelId);
                msg.put("fromId", from.id());
                msg.put("fromName", from.name());
                msg.put("toId", toId);
                msg.put("toName", to.name());
                msg.put("text", limit(text, MAX_AI_TEXT_LEN));
                msg.put("purpose", str(raw.get("purpose")).isBlank() ? "info" : str(raw.get("purpose")));
                msg.put("expectsReply", Boolean.TRUE.equals(raw.get("expectsReply")) || toBool(raw.get("expectsReply")));
                msg.put("turn", turn);
                msg.put("status", "pending");
                msg.put("playerChannel", isAiOnlyChannel(from, to) ? false : true);
                messages.add(msg);
                added++;
                if (isAiOnlyChannel(from, to) && aiMessageCount(messages, channelId, turn) >= MAX_AI_THREAD_MESSAGES) {
                    msg.put("threadClosed", true);
                }
            }
        }
        trimMessages(st, messages);
    }

    // ================= 查询 / 玩家 =================

    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> pendingFor(SaveState st, String actorId) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (st == null || actorId == null || actorId.isBlank()) return out;
        List<Map<String, Object>> fromPlayer = new ArrayList<>();
        List<Map<String, Object>> aiOnly = new ArrayList<>();
        for (Map<String, Object> m : messageList(st, false)) {
            if (!"pending".equals(str(m.get("status")))) continue;
            if (!actorId.equals(str(m.get("toId")))) continue;
            Map<String, Object> v = new LinkedHashMap<>();
            for (String key : List.of("id", "channelId", "fromId", "fromName", "toId", "toName", "text",
                    "purpose", "expectsReply", "turn", "threadClosed", "playerChannel")) {
                if (m.get(key) != null) v.put(key, m.get(key));
            }
            if (Boolean.TRUE.equals(m.get("playerChannel"))) fromPlayer.add(v);
            else aiOnly.add(v);
        }
        aiOnly.sort(Comparator.comparingInt(m -> StateData.num(m.get("turn"), 0)));
        String playerId = st.getPlayerId() == null ? "" : st.getPlayerId();
        // 主角私聊与玩家发起的私聊不截断；普通 AI 收件箱只注入最新 5 条 AI 私聊，避免上下文膨胀
        if (!actorId.equals(playerId) && aiOnly.size() > MAX_INBOX_PENDING) {
            aiOnly = new ArrayList<>(aiOnly.subList(aiOnly.size() - MAX_INBOX_PENDING, aiOnly.size()));
        }
        out.addAll(aiOnly);
        out.addAll(fromPlayer);
        out.sort(Comparator.comparingInt(m -> StateData.num(m.get("turn"), 0)));
        return out;
    }

    /** 某个角色自己发出的私聊（最近 12 条，含收件人/正文/状态），用于让 AI 记得自己私下问过什么 */
    public List<Map<String, Object>> sentMessagesFor(SaveState st, String actorId) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (st == null || actorId == null || actorId.isBlank()) return out;
        for (Map<String, Object> m : messageList(st, false)) {
            if (!actorId.equals(str(m.get("fromId")))) continue;
            Map<String, Object> v = new LinkedHashMap<>();
            for (String key : List.of("id", "channelId", "fromId", "fromName", "toId", "toName", "text",
                    "purpose", "expectsReply", "turn", "status", "threadClosed", "playerChannel")) {
                if (m.get(key) != null) v.put(key, m.get(key));
            }
            out.add(v);
        }
        out.sort(Comparator.comparingInt(m -> StateData.num(m.get("turn"), 0)));
        if (out.size() > 12) out = new ArrayList<>(out.subList(out.size() - 12, out.size()));
        return out;
    }

    public Set<String> pendingTargetIds(SaveState st) {
        Set<String> ids = new LinkedHashSet<>();
        if (st == null) return ids;
        for (Map<String, Object> m : messageList(st, false)) {
            if ("pending".equals(str(m.get("status"))) && m.get("toId") != null) ids.add(str(m.get("toId")));
        }
        return ids;
    }

    public Map<String, Object> publicPlayerState(SaveState st) {
        Map<String, Object> out = new LinkedHashMap<>();
        String playerId = st == null || st.getPlayerId() == null ? "" : st.getPlayerId();
        out.put("privateMessages", pendingForPlayer(st, playerId));
        out.put("privateTargets", privateTargetsForPlayer(st));
        return out;
    }

    /** 玩家视角的待回复私聊：发送者按主角认知称呼显示，文本按主角知识边界清一次 */
    public List<Map<String, Object>> pendingForPlayer(SaveState st, String playerId) {
        List<Map<String, Object>> raw = pendingFor(st, playerId);
        ActorView observer = playerId == null || playerId.isBlank() ? null : actorReader.find(playerId).orElse(null);
        if (observer == null) return raw;
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> m : raw) {
            Map<String, Object> v = new LinkedHashMap<>(m);
            ActorView from = actorReader.find(str(m.get("fromId"))).orElse(null);
            if (from != null) v.put("fromName", shownName(st, observer, from, m.get("fromName")));
            if (m.get("text") != null) v.put("text", observerTextSanitizer.sanitizeForObserverView(st, observer, String.valueOf(m.get("text"))));
            out.add(v);
        }
        return out;
    }

    private String shownName(SaveState st, ActorView observer, ActorView subject, Object fallback) {
        String shown = knowledgeService.displayNameForView(observer.id(), subject);
        if (shown == null || shown.isBlank()) shown = fallback == null ? "" : String.valueOf(fallback);
        return observerTextSanitizer.sanitizeForObserverView(st, observer, shown);
    }

    /** 玩家可发起私聊的联系人：队伍/临时同行者、主角已有认知关系、共同经历事件、已有私聊线程或提议往来的人；不含未接触的公开 NPC */
    public List<Map<String, Object>> privateTargetsForPlayer(SaveState st) {
        if (st == null) return List.of();
        String playerId = st.getPlayerId() == null ? "" : st.getPlayerId();
        if (playerId.isBlank()) return List.of();
        Set<String> contactIds = contactableActorIds(st, playerId);
        SaveStateData stateData = SaveStateData.of(st);
        Map<String, Object> status = stateData.npcStatus();
        List<String> partyOrder = stateData.party();
        List<ActorView> contacts = new ArrayList<>();
        for (ActorView a : actorReader.all()) {
            if (a == null || a.kind() != ActorKind.INDIVIDUAL) continue;
            if (playerId.equals(a.id()) || !contactIds.contains(a.id())) continue;
            Object stv = status.get(a.name());
            if ("dead".equals(stv) || "captured".equals(stv) || "left".equals(stv)) continue;
            contacts.add(a);
        }
        contacts.sort(Comparator
                .comparingInt((ActorView a) -> {
                    int idx = partyOrder.indexOf(a.id());
                    return idx >= 0 ? idx : Integer.MAX_VALUE;
                })
                .thenComparing(a -> a.name() == null ? "" : a.name()));
        List<Map<String, Object>> out = new ArrayList<>();
        ActorView observer = actorReader.find(playerId).orElse(null);
        for (ActorView a : contacts) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("name", observer == null ? a.name() : shownName(st, observer, a, a.name()));
            String role = a.role();
            if (!role.isBlank()) row.put("role", role);
            out.add(row);
        }
        return out;
    }

    /** 主角当前是否可以联系该角色（私聊/劝说提案等共用同一联系人边界） */
    public boolean isContactable(SaveState st, String actorId) {
        if (st == null || actorId == null || actorId.isBlank()) return false;
        String playerId = st.getPlayerId() == null ? "" : st.getPlayerId();
        if (playerId.isBlank() || playerId.equals(actorId)) return false;
        return contactableActorIds(st, playerId).contains(actorId);
    }

    private Set<String> contactableActorIds(SaveState st, String playerId) {
        Set<String> ids = new LinkedHashSet<>();
        ActorView player = actorReader.find(playerId).orElse(null);
        // 1) 队伍成员与临时同行者（含远程队友）
        ids.addAll(SaveStateData.of(st).party());
        Map<String, Object> partyStatus = SaveStateData.of(st).partyStatus();
        for (Map.Entry<String, Object> e : partyStatus.entrySet()) {
            if (e.getKey() == null || !(e.getValue() instanceof Map<?, ?> em)) continue;
            if (!"with".equals(String.valueOf(em.get("mode")))) continue;
            ActorView a = actorReader.find(e.getKey()).orElse(null);
            if (a != null) ids.add(a.id());
        }
        // 2) 主角自己的认知/关系种子
        if (player != null) {
            for (Map<String, Object> r : player.data().relations()) {
                if (r.get("subject") != null) {
                    ActorView a = actorReader.find(String.valueOf(r.get("subject"))).orElse(null);
                    if (a != null) ids.add(a.id());
                }
            }
            for (String key : player.data().impressions().keySet()) {
                ActorView a = actorReader.find(key).orElse(null);
                if (a != null) ids.add(a.id());
            }
        }
        // 3) 已有私聊线程
        for (Map<String, Object> m : messageList(st, false)) {
            if (playerId.equals(str(m.get("fromId")))) {
                ActorView a = actorReader.find(str(m.get("toId"))).orElse(null);
                if (a != null) ids.add(a.id());
            } else if (playerId.equals(str(m.get("toId")))) {
                ActorView a = actorReader.find(str(m.get("fromId"))).orElse(null);
                if (a != null) ids.add(a.id());
            }
        }
        // 4) 与主角有提议往来（发给主角或主角发给它）
        Map<String, Object> proposals = SaveStateData.of(st).pendingProposals();
        for (Object o : proposals.values()) {
            if (!(o instanceof Map<?, ?> p)) continue;
            String fromId = str(p.get("fromId"));
            String toId = str(p.get("toId"));
            if (!playerId.equals(fromId) && !playerId.equals(toId)) continue;
            String otherId = playerId.equals(fromId) ? toId : fromId;
            ActorView a = actorReader.find(otherId).orElse(null);
            if (a != null) ids.add(a.id());
        }
        // 5) 与主角共同出现在同一条事件里（见过/接触过）
        try {
            for (EventActor mine : eventActorRepo.findByActorId(playerId)) {
                if (mine == null || mine.getEventId() == null) continue;
                for (EventActor ea : eventActorRepo.findByEventId(mine.getEventId())) {
                    if (ea == null || ea.getActorId() == null || playerId.equals(ea.getActorId())) continue;
                    ActorView a = actorReader.find(ea.getActorId()).orElse(null);
                    if (a != null) ids.add(a.id());
                }
            }
        } catch (Exception ignored) {
        }
        // 6) 同地区的公开已知角色，以及有远程联系手段的已知角色（例如远程技术支援）
        String playerRegion = actorLocationService.currentPlayerRegionId(st);
        for (ActorView a : actorReader.all()) {
            if (a == null || a.kind() != ActorKind.INDIVIDUAL || playerId.equals(a.id())) continue;
            boolean knownPublic = a.known();
            if (!knownPublic) continue;
            if (!playerRegion.isBlank() && playerRegion.equals(actorLocationService.effectiveRegionIdView(st, a))) {
                ids.add(a.id());
            }
            if (a.remote()) ids.add(a.id());
        }
        ids.remove(playerId);
        return ids;
    }

    /** 玩家主动发起私聊：不做轮数/收件箱上限（仅长度与知识权限校验），下一回合由目标角色 Agent 收到 */
    public Map<String, Object> sendPlayerMessage(SaveState st, String targetRaw, String text) {
        if (st == null) throw new IllegalStateException("No save found");
        String playerId = st.getPlayerId() == null ? "" : st.getPlayerId();
        ActorView player = actorReader.find(playerId).orElse(null);
        if (player == null) throw new IllegalStateException("Protagonist character not found");
        String key = limit(str(targetRaw), 80);
        if (key.isBlank()) throw new IllegalArgumentException("target is required");
        ActorView to = actorReader.find(key).orElse(null);
        if (to == null || to.kind() != ActorKind.INDIVIDUAL) {
            throw new IllegalArgumentException("Target character not found: " + key);
        }
        if (to.id().equals(playerId)) throw new IllegalArgumentException("Cannot send a private message to yourself");
        Map<String, Object> status = SaveStateData.of(st).npcStatus();
        String statusVal = str(status.get(to.name()));
        if ("dead".equals(statusVal) || "captured".equals(statusVal) || "left".equals(statusVal)) {
            throw new IllegalArgumentException("Target character is not available: " + to.name());
        }
        if (!contactableActorIds(st, playerId).contains(to.id())) {
            throw new IllegalArgumentException("Target character is not a known contact: " + to.name());
        }
        String clean = limit(text, MAX_PLAYER_TEXT_LEN);
        if (clean.isBlank()) throw new IllegalArgumentException("message text is required");
        ensureNoLeak(st, to, clean);
        List<Map<String, Object>> messages = messageList(st, true);
        int turn = SaveStateData.of(st).turnNo() + 1;
        for (Map<String, Object> old : messages) {
            if ("pending".equals(str(old.get("status"))) && to.id().equals(str(old.get("fromId")))
                    && playerId.equals(str(old.get("toId")))) {
                old.put("status", "replied");
                old.put("repliedTurn", turn);
            }
        }
        Map<String, Object> msg = new LinkedHashMap<>();
        msg.put("id", "pmsg_" + randomSuffix());
        msg.put("channelId", channelId(playerId, to.id()));
        msg.put("fromId", playerId);
        msg.put("fromName", player.name());
        msg.put("toId", to.id());
        msg.put("toName", to.name());
        msg.put("text", clean);
        msg.put("purpose", "info");
        msg.put("expectsReply", true);
        msg.put("turn", turn);
        msg.put("status", "pending");
        msg.put("playerChannel", true);
        messages.add(msg);
        trimMessages(st, messages);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("sent", true);
        out.put("message", msg);
        out.putAll(publicPlayerState(st));
        return out;
    }

    /** 玩家回复一条发给自己的私聊：不做硬性轮数限制（仅长度限制），下一回合由目标角色 Agent 收到 */
    @SuppressWarnings("unchecked")
    public Map<String, Object> applyPlayerReply(SaveState st, String messageId, String text) {
        if (st == null) throw new IllegalStateException("No save found");
        String playerId = st.getPlayerId() == null ? "" : st.getPlayerId();
        String clean = limit(text, MAX_PLAYER_TEXT_LEN);
        if (clean.isBlank()) throw new IllegalArgumentException("reply text is required");
        List<Map<String, Object>> messages = messageList(st, true);
        Map<String, Object> target = null;
        for (Map<String, Object> m : messages) {
            if (messageId != null && messageId.equals(str(m.get("id")))) { target = m; break; }
        }
        if (target == null || !"pending".equals(str(target.get("status"))) || !playerId.equals(str(target.get("toId")))) {
            throw new IllegalArgumentException("Private message not found or already answered: " + messageId);
        }
        ActorView player = actorReader.find(playerId).orElse(null);
        if (player == null) throw new IllegalStateException("Protagonist character not found");
        ActorView other = actorReader.find(str(target.get("fromId"))).orElse(null);
        if (other == null) throw new IllegalArgumentException("Sender character not found");
        ensureNoLeak(st, other, clean);
        int turn = SaveStateData.of(st).turnNo() + 1;
        target.put("status", "replied");
        target.put("repliedTurn", turn);
        Map<String, Object> reply = new LinkedHashMap<>();
        reply.put("id", "pmsg_" + randomSuffix());
        reply.put("channelId", channelId(playerId, other.id()));
        reply.put("fromId", playerId);
        reply.put("fromName", player.name());
        reply.put("toId", other.id());
        reply.put("toName", other.name());
        reply.put("text", clean);
        reply.put("purpose", "info");
        reply.put("expectsReply", true);
        reply.put("turn", turn);
        reply.put("status", "pending");
        reply.put("playerChannel", true);
        messages.add(reply);
        trimMessages(st, messages);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("replied", true);
        out.put("messageId", messageId);
        out.put("reply", reply);
        out.putAll(publicPlayerState(st));
        return out;
    }

    private void ensureNoLeak(SaveState st, ActorView target, String text) {
        List<String> leaks = knowledgeValidator.checkPromptLeakView(st, target, text);
        if (leaks != null && !leaks.isEmpty()) {
            log.warn(PromptLabels.get("private_message.004"), target.id(), String.join(PromptLabels.get("private_message.005"), leaks));
            throw new IllegalArgumentException("Private message contains restricted knowledge the recipient cannot know");
        }
    }

    // ================= 内部工具 =================

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> messageList(SaveState st, boolean create) {
        Object raw = st.getData().get(KEY);
        if (raw instanceof List<?> l) {
            // 直接返回存档内的 live 列表：调用方会 add / 修改消息 map 状态，必须写回同一列表
            return (List<Map<String, Object>>) l;
        }
        List<Map<String, Object>> list = new ArrayList<>();
        if (create) st.getData().put(KEY, list);
        return list;
    }

    private void trimMessages(SaveState st, List<Map<String, Object>> messages) {
        if (messages.size() <= 120) return;
        List<Map<String, Object>> pending = new ArrayList<>();
        List<Map<String, Object>> resolved = new ArrayList<>();
        for (Map<String, Object> m : messages) {
            if ("pending".equals(str(m.get("status")))) pending.add(m);
            else resolved.add(m);
        }
        resolved.sort(Comparator.comparingInt(m -> StateData.num(m.get("turn"), StateData.num(m.get("repliedTurn"), 0))));
        List<Map<String, Object>> kept = new ArrayList<>();
        int keepResolved = Math.max(0, 100 - pending.size());
        if (resolved.size() > keepResolved) resolved = new ArrayList<>(resolved.subList(resolved.size() - keepResolved, resolved.size()));
        kept.addAll(resolved);
        kept.addAll(pending);
        st.getData().put(KEY, kept);
    }

    private static int pendingInboxCount(List<Map<String, Object>> messages, String toId) {
        int count = 0;
        for (Map<String, Object> m : messages) {
            if ("pending".equals(str(m.get("status"))) && toId.equals(str(m.get("toId")))) count++;
        }
        return count;
    }

    private static int aiMessageCount(List<Map<String, Object>> messages, String channelId, int currentTurn) {
        int count = 0;
        int fromTurn = currentTurn - AI_THREAD_WINDOW_TURNS + 1;
        for (Map<String, Object> m : messages) {
            if (!channelId.equals(str(m.get("channelId"))) || Boolean.TRUE.equals(m.get("playerChannel"))) continue;
            int turn = StateData.num(m.get("turn"), 0);
            if (turn > 0 && turn < fromTurn) continue; // 旧线程休眠后可在新窗口再开启
            count++;
        }
        return count;
    }

    private static boolean isAiOnlyChannel(ActorView from, ActorView to) {
        return from.control() != Control.PLAYER && to.control() != Control.PLAYER;
    }

    public static String channelId(String aId, String bId) {
        String a = aId == null ? "" : aId;
        String b = bId == null ? "" : bId;
        return a.compareTo(b) <= 0 ? "dm:" + a + "|" + b : "dm:" + b + "|" + a;
    }

    private static boolean toBool(Object v) {
        if (v instanceof Boolean b) return b;
        return v != null && ("true".equalsIgnoreCase(String.valueOf(v)) || "1".equals(String.valueOf(v)));
    }

    private static String randomSuffix() {
        StringBuilder sb = new StringBuilder();
        java.util.concurrent.ThreadLocalRandom r = java.util.concurrent.ThreadLocalRandom.current();
        for (int i = 0; i < 8; i++) sb.append(ID_CHARS.charAt(r.nextInt(ID_CHARS.length())));
        return sb.toString();
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o).trim();
    }

    private static String limit(String s, int max) {
        if (s == null) return "";
        String t = s.trim();
        return t.length() > max ? t.substring(0, max) : t;
    }
}
