package com.wanxiang.engine.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanxiang.engine.entity.Event;
import com.wanxiang.engine.entity.EventActor;
import com.wanxiang.engine.entity.EventRole;
import com.wanxiang.engine.entity.SaveState;
import com.wanxiang.engine.entity.Scope;
import com.wanxiang.engine.repo.EventActorRepo;
import com.wanxiang.engine.repo.EventRepo;
import com.wanxiang.engine.service.prompt.PromptLabels;
import com.wanxiang.engine.service.read.ActorReader;
import com.wanxiang.engine.service.read.ActorView;
import com.wanxiang.engine.service.turn.TurnStateApplier;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 游戏内定时事件：
 * - 剧本静态时间锚点（SaveState.data.anchors，来自 world.json）到点触发；
 * - 事实层可在 deltas.scheduled_events 里登记未来事件（相对分钟/小时，或指定 day/hour/minute）；
 * - 到点后由引擎写入事件日志（玩家作为目击者时进入 /api/events 与回合响应）、推进效果并注入下一回合事实上下文；
 * - 不是现实时间定时器：只在回合推进游戏时钟后检查触发。
 * 定时事件列表随存档/快照/回滚恢复，reset 清空。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ScheduledEventService {

    public static final String KEY = "scheduledEvents";
    public static final String NOTICES_KEY = "scheduledNotices";
    public static final int MAX_PENDING = 12;
    public static final int MAX_NEW_PER_TURN = 3;
    public static final int MAX_HORIZON_MINUTES = 14 * 24 * 60;

    private final ObjectMapper om;
    private final IdGen idGen;
    private final EventRepo eventRepo;
    private final EventActorRepo eventActorRepo;
    private final ActorReader actorReader;
    private final TurnStateApplier turnStateApplier;
    private final WorldIntentService worldIntentService;

    // ================= 登记（deltas.scheduled_events） =================

    public int scheduleFromDeltas(SaveState st, JsonNode deltas, int turn) {
        if (st == null || deltas == null) return 0;
        JsonNode arr = deltas.path("scheduled_events");
        if (!arr.isArray() || arr.isEmpty()) return 0;
        List<Map<String, Object>> list = eventList(st, true);
        int now = currentTotalMinutes(st);
        String playerId = st.getPlayerId() == null ? "" : st.getPlayerId();
        int added = 0;
        for (JsonNode node : arr) {
            if (added >= MAX_NEW_PER_TURN) break;
            if (node == null || !node.isObject()) continue;
            String text = limit(firstText(node, "event", "title", "summary", "text"), 200);
            if (text.isBlank()) continue;
            Integer due = parseDueTotal(node, now);
            if (due == null) {
                log.info(PromptLabels.get("scheduled_event.001"), text);
                continue;
            }
            boolean duplicate = false;
            int pending = 0;
            for (Map<String, Object> old : list) {
                if (!"pending".equals(str(old.get("status")))) continue;
                pending++;
                if (StateData.num(old.get("dueTotalMinutes"), -1) == due && text.equals(str(old.get("event")))) {
                    duplicate = true;
                }
            }
            if (duplicate) continue;
            if (pending >= MAX_PENDING) {
                log.info(PromptLabels.get("scheduled_event.002"), text);
                break;
            }
            boolean visible = !node.has("visible") || boolVal(node.path("visible").isBoolean()
                    ? node.path("visible").asBoolean(true) : node.path("visible").asText(""), true);
            List<String> witnesses = resolveWitnesses(st, node.path("witnessed_by"), visible, playerId);
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", idGen.next("se"));
            row.put("event", text);
            row.put("notice", limit(firstText(node, "notice", "missEffect"), 160));
            row.put("dueTotalMinutes", due);
            int[] dueClock = fromTotalMinutes(due);
            row.put("dueDay", dueClock[0]);
            row.put("dueHour", dueClock[1]);
            row.put("dueMinute", dueClock[2]);
            row.put("visible", visible);
            row.put("witnessedBy", witnesses);
            if (node.path("effects").isObject()) {
                row.put("effects", om.convertValue(node.path("effects"), LinkedHashMap.class));
            }
            row.put("status", "pending");
            row.put("createdTurn", turn);
            list.add(row);
            added++;
        }
        if (added > 0) {
            st.getData().put(KEY, list);
            log.info(PromptLabels.get("scheduled_event.003"), added, list.stream()
                    .filter(x -> "pending".equals(str(x.get("status")))).count());
        }
        return added;
    }

    private Integer parseDueTotal(JsonNode node, int now) {
        int minutes = node.path("inMinutes").asInt(0);
        if (minutes <= 0) minutes = node.path("in_minutes").asInt(0);
        if (minutes > 0) {
            if (minutes > MAX_HORIZON_MINUTES) minutes = MAX_HORIZON_MINUTES;
            return now + minutes;
        }
        int hours = node.path("inHours").asInt(0);
        if (hours <= 0) hours = node.path("in_hours").asInt(0);
        if (hours > 0) {
            int total = hours * 60;
            if (total > MAX_HORIZON_MINUTES) total = MAX_HORIZON_MINUTES;
            return now + total;
        }
        if (!node.has("day")) return null;
        int day = node.path("day").asInt(-1);
        int hour = node.path("hour").asInt(-1);
        int minute = node.path("minute").asInt(0);
        if (day < 1 || hour < 0 || hour > 23 || minute < 0 || minute > 59) return null;
        int due = day * 24 * 60 + hour * 60 + minute;
        if (due <= now || due - now > MAX_HORIZON_MINUTES) return null;
        return due;
    }

    // ================= 到点触发 =================

    /**
     * 在时钟推进后调用：触发到期的静态时间锚点与动态定时事件。
     * @return 玩家可见的触发摘要（用于回合响应/前端提示）
     */
    public List<Map<String, Object>> processDue(SaveState st, List<String> eventIds, int turn) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (st == null) return out;
        int now = currentTotalMinutes(st);
        String playerId = st.getPlayerId() == null ? "" : st.getPlayerId();
        List<String> anchorNotices = StateData.stringList(st, "anchorNotices");
        List<String> scheduledNotices = StateData.stringList(st, NOTICES_KEY);

        // 1) 剧本静态时间锚点
        Object rawAnchors = st.getData().get("anchors");
        if (rawAnchors instanceof List<?> anchors && !anchors.isEmpty()) {
            List<String> fired = StateData.stringList(st, "anchorsFired");
            boolean changed = false;
            int idx = 0;
            for (Object o : anchors) {
                int i = idx++;
                if (!(o instanceof Map<?, ?> a)) continue;
                String id = str(a.get("id"));
                if (id.isBlank()) id = "anchor_" + i;
                if (fired.contains(id)) continue;
                int day = StateData.num(a.get("day"), 1);
                int hour = StateData.num(a.get("hour"), 0);
                int minute = StateData.num(a.get("minute"), 0);
                if (hour < 0 || hour > 23 || minute < 0 || minute > 59) continue;
                int due = day * 24 * 60 + hour * 60 + minute;
                if (now < due) continue;
                fired.add(id);
                changed = true;
                String text = limit(firstText(a.get("event"), PromptLabels.get("scheduled_event.004")), 200);
                Object visibleRaw = a.get("visible");
                boolean visible = visibleRaw == null || boolVal(visibleRaw, true);
                Object witnessRaw = a.containsKey("witnessed_by") ? a.get("witnessed_by") : a.get("witnessedBy");
                List<String> witnesses = resolveWitnesses(st, witnessRaw, visible, playerId);
                String miss = str(a.get("missEffect"));
                String extra = str(a.get("notice"));
                StringBuilder notice = new StringBuilder(PromptLabels.get("scheduled_event.005")).append(text);
                if (!miss.isBlank()) notice.append(PromptLabels.get("scheduled_event.006")).append(miss).append(PromptLabels.get("scheduled_event.007"));
                if (!extra.isBlank()) notice.append(PromptLabels.get("scheduled_event.008")).append(extra);
                anchorNotices.add(notice.toString());
                Map<String, Object> effects = a.get("effects") instanceof Map<?, ?> em ? copyMap(em) : Map.of();
                Map<String, Object> view = fire(st, "anchor", id, text, witnesses, notice.toString(),
                        effects, eventIds, turn, now, playerId);
                if (view != null) out.add(view);
            }
            if (changed) {
                st.getData().put("anchorsFired", fired);
            }
        }

        // 2) 动态定时事件
        List<Map<String, Object>> list = eventList(st, false);
        boolean changed = false;
        for (Map<String, Object> row : list) {
            if (!"pending".equals(str(row.get("status")))) continue;
            int due = StateData.num(row.get("dueTotalMinutes"), Integer.MAX_VALUE);
            if (now < due) continue;
            String text = limit(firstText(row.get("event"), PromptLabels.get("scheduled_event.009")), 200);
            List<String> witnesses = resolveWitnesses(st, row.get("witnessedBy"), boolVal(row.get("visible"), true), playerId);
            String extra = str(row.get("notice"));
            String notice = PromptLabels.get("scheduled_event.010") + text + (extra.isBlank() ? "" : PromptLabels.get("scheduled_event.006") + extra + PromptLabels.get("scheduled_event.007"));
            scheduledNotices.add(notice);
            Map<String, Object> effects = row.get("effects") instanceof Map<?, ?> em ? copyMap(em) : Map.of();
            Map<String, Object> view = fire(st, "scheduled", str(row.get("id")), text,
                    witnesses, notice, effects, eventIds, turn, now, playerId);
            row.put("status", "fired");
            row.put("firedTurn", turn);
            row.put("firedAtTotal", now);
            if (view != null) {
                row.put("firedEventId", view.get("id"));
                out.add(view);
            }
            changed = true;
            log.info(PromptLabels.get("scheduled_event.011"), text, due, now);
        }
        if (changed) {
            trimEvents(st, list);
        }
        st.getData().put("anchorNotices", anchorNotices);
        st.getData().put(NOTICES_KEY, scheduledNotices);
        return out;
    }

    private Map<String, Object> fire(SaveState st, String kind, String sourceId, String text,
                                     List<String> witnesses, String notice, Map<String, Object> effects,
                                     List<String> eventIds, int turn, int now, String playerId) {
        String prefix = "anchor".equals(kind) ? PromptLabels.get("scheduled_event.012") : PromptLabels.get("scheduled_event.013");
        String summary = limit(prefix + text, 1000);
        Event e = Event.builder().id(idGen.next("e")).day(st.getDay()).hour(st.getHour()).minute(st.getMinute())
                .regionId(st.getLocationId()).summary(summary)
                .importance("anchor".equals(kind) ? 0.8 : 0.7)
                .scope(Scope.REGIONAL).turnNo(turn).build();
        eventRepo.save(e);
        if (eventIds != null) eventIds.add(e.getId());
        for (String actorId : witnesses) {
            eventActorRepo.save(EventActor.builder().eventId(e.getId()).actorId(actorId)
                    .role(actorId.equals(playerId) ? EventRole.ACTOR : EventRole.WITNESS).build());
        }
        applyEffects(st, effects, text);
        if (!playerId.isBlank() && witnesses.contains(playerId)) {
            Map<String, Object> view = new LinkedHashMap<>();
            view.put("id", e.getId());
            view.put("kind", kind);
            view.put("sourceId", sourceId);
            view.put("event", text);
            view.put("notice", notice);
            int[] clock = fromTotalMinutes(now);
            view.put("day", clock[0]);
            view.put("hour", clock[1]);
            view.put("minute", clock[2]);
            return view;
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    private void applyEffects(SaveState st, Map<String, Object> effects, String label) {
        if (effects == null || effects.isEmpty()) return;
        try {
            if (effects.get("flags") instanceof Map<?, ?> flags && !flags.isEmpty()) {
                turnStateApplier.applyFlags(st, om.valueToTree(flags));
            }
            if (effects.get("facts") instanceof List<?> facts && !facts.isEmpty()) {
                turnStateApplier.applyDynamicFacts(st, om.valueToTree(facts));
            }
            if (effects.get("affinity") instanceof Map<?, ?> affinity && !affinity.isEmpty()) {
                turnStateApplier.applyAffinity(st, om.valueToTree(affinity), PromptLabels.get("scheduled_event.014") + label);
            }
            if (effects.get("intents") instanceof List<?> intents && !intents.isEmpty()) {
                worldIntentService.startIntents(st, om.valueToTree(intents));
            }
            if (effects.get("items") != null) {
                turnStateApplier.applyItems(st, om.valueToTree(effects.get("items")));
            }
        } catch (Exception ex) {
            log.warn(PromptLabels.get("scheduled_event.015"), label, ex.getMessage());
        }
    }

    // ================= 查询 / 清理 =================

    /** 玩家可见的定时事件（包含待触发与已触发；供调试/状态接口使用，不暴露隐藏事件） */
    public List<Map<String, Object>> publicEvents(SaveState st) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (st == null) return out;
        String playerId = st.getPlayerId() == null ? "" : st.getPlayerId();
        for (Map<String, Object> row : eventList(st, false)) {
            if (!boolVal(row.get("visible"), true)) continue;
            List<String> witnesses = witnesses(row.get("witnessedBy"));
            if (!playerId.isBlank() && !witnesses.isEmpty() && !witnesses.contains(playerId)) continue;
            Map<String, Object> v = new LinkedHashMap<>();
            for (String key : List.of("id", "event", "dueDay", "dueHour", "dueMinute", "dueTotalMinutes",
                    "status", "notice", "createdTurn", "firedTurn")) {
                if (row.get(key) != null) v.put(key, row.get(key));
            }
            out.add(v);
        }
        return out;
    }

    public void clear(SaveState st) {
        if (st == null) return;
        st.getData().remove(KEY);
        st.getData().remove(NOTICES_KEY);
        st.getData().remove("anchorsFired");
        st.getData().remove("anchorNotices");
    }

    // ================= 内部工具 =================

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> eventList(SaveState st, boolean create) {
        Object raw = st.getData().get(KEY);
        if (raw instanceof List<?> l) return (List<Map<String, Object>>) l;
        List<Map<String, Object>> list = new ArrayList<>();
        if (create) st.getData().put(KEY, list);
        return list;
    }

    private void trimEvents(SaveState st, List<Map<String, Object>> list) {
        if (list.size() <= 40) {
            st.getData().put(KEY, list);
            return;
        }
        List<Map<String, Object>> pending = new ArrayList<>();
        List<Map<String, Object>> done = new ArrayList<>();
        for (Map<String, Object> row : list) {
            if ("pending".equals(str(row.get("status")))) pending.add(row);
            else done.add(row);
        }
        List<Map<String, Object>> kept = new ArrayList<>();
        int keepDone = Math.max(0, 30 - pending.size());
        if (done.size() > keepDone) done = new ArrayList<>(done.subList(done.size() - keepDone, done.size()));
        kept.addAll(done);
        kept.addAll(pending);
        st.getData().put(KEY, kept);
    }

    private List<String> resolveWitnesses(SaveState st, Object raw, boolean visible, String playerId) {
        Set<String> ids = new LinkedHashSet<>();
        if (raw instanceof List<?> list) {
            for (Object o : list) addWitness(ids, o);
        } else if (raw != null) {
            addWitness(ids, raw);
        }
        if (visible && playerId != null && !playerId.isBlank()) ids.add(playerId);
        if (!visible) ids.remove(playerId);
        return new ArrayList<>(ids);
    }

    private void addWitness(Set<String> ids, Object raw) {
        if (raw == null) return;
        String key = String.valueOf(raw).trim();
        if (key.isEmpty()) return;
        String id = actorReader.find(key).map(ActorView::id).orElse(null);
        if (id != null && !id.isBlank()) ids.add(id);
    }

    private static List<String> witnesses(Object raw) {
        List<String> out = new ArrayList<>();
        if (raw instanceof List<?> l) for (Object o : l) if (o != null) out.add(String.valueOf(o));
        return out;
    }

    private static Map<String, Object> copyMap(Map<?, ?> m) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (Map.Entry<?, ?> e : m.entrySet()) out.put(String.valueOf(e.getKey()), e.getValue());
        return out;
    }

    private static String firstText(Object... values) {
        for (Object v : values) {
            if (v == null) continue;
            String s = String.valueOf(v).trim();
            if (!s.isBlank()) return s;
        }
        return "";
    }

    private static String firstText(JsonNode node, String... keys) {
        for (String key : keys) {
            if (node.has(key) && !node.path(key).isNull()) {
                String s = node.path(key).asText("").trim();
                if (!s.isBlank()) return s;
            }
        }
        return "";
    }

    private static boolean boolVal(Object v, boolean def) {
        if (v == null) return def;
        if (v instanceof Boolean b) return b;
        String s = String.valueOf(v).trim();
        if (s.isEmpty()) return def;
        return "true".equalsIgnoreCase(s) || "1".equals(s);
    }

    public static int currentTotalMinutes(SaveState st) {
        return st.getDay() * 24 * 60 + st.getHour() * 60 + st.getMinute();
    }

    private static int[] fromTotalMinutes(int total) {
        int day = total / (24 * 60);
        int rem = total % (24 * 60);
        return new int[]{day, rem / 60, rem % 60};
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
