package com.wanxiang.engine.domain.combat;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** 战斗遭遇状态；内部 roundNo 独立于外层 turnNo，整场结束才提交外层故事回合。 */
public record CombatState(
        String encounterId,
        int roundNo,
        List<String> turnOrder,
        int activeTurnIndex,
        List<CombatantState> combatants,
        int elapsedMinutes,
        long revision,
        List<CombatLogEntry> log
) {
    /** 单场战斗日志上限：保留最近条目，避免长遭遇让存档/快照无限膨胀。 */
    public static final int MAX_LOG_ENTRIES = 200;

    public CombatState {
        encounterId = encounterId == null ? "" : encounterId.trim();
        if (encounterId.isBlank()) throw new IllegalArgumentException("encounterId is required");
        if (roundNo < 0) throw new IllegalArgumentException("roundNo cannot be negative");
        if (revision < 0) throw new IllegalArgumentException("revision cannot be negative");
        turnOrder = copyStrings(turnOrder);
        if (turnOrder.isEmpty()) {
            if (activeTurnIndex != 0) throw new IllegalArgumentException("activeTurnIndex must be 0 when turnOrder is empty");
        } else if (activeTurnIndex < 0 || activeTurnIndex >= turnOrder.size()) {
            throw new IllegalArgumentException("activeTurnIndex out of range");
        }
        combatants = combatants == null ? List.of() : List.copyOf(combatants);
        if (elapsedMinutes < 0) throw new IllegalArgumentException("elapsedMinutes cannot be negative");
        if (log == null || log.isEmpty()) {
            log = List.of();
        } else if (log.size() > MAX_LOG_ENTRIES) {
            log = List.copyOf(log.subList(log.size() - MAX_LOG_ENTRIES, log.size()));
        } else {
            log = List.copyOf(log);
        }
    }

    public Optional<CombatantState> combatant(String actorId) {
        if (actorId == null || actorId.isBlank()) return Optional.empty();
        return combatants.stream().filter(c -> c != null && actorId.trim().equals(c.actorId())).findFirst();
    }

    /** 替换同 actorId 战斗者，不存在则追加。 */
    public CombatState withCombatant(CombatantState updated) {
        if (updated == null) throw new IllegalArgumentException("Combatant state is required");
        List<CombatantState> next = new ArrayList<>();
        boolean replaced = false;
        for (CombatantState c : combatants) {
            if (c != null && updated.actorId().equals(c.actorId())) {
                next.add(updated);
                replaced = true;
            } else if (c != null) {
                next.add(c);
            }
        }
        if (!replaced) next.add(updated);
        return new CombatState(encounterId, roundNo, turnOrder, activeTurnIndex, next, elapsedMinutes, revision, log);
    }

    public CombatState withRevision(long nextRevision) {
        if (nextRevision < 0) throw new IllegalArgumentException("revision cannot be negative");
        return new CombatState(encounterId, roundNo, turnOrder, activeTurnIndex, combatants, elapsedMinutes, nextRevision, log);
    }

    public CombatState appendLog(CombatLogEntry entry) {
        if (entry == null) return this;
        List<CombatLogEntry> next = new ArrayList<>(log);
        next.add(entry);
        return new CombatState(encounterId, roundNo, turnOrder, activeTurnIndex, combatants, elapsedMinutes, revision, next);
    }

    /** 扣减 HP，最低到 0；不会自动添加死亡状态。 */
    public CombatState damage(String actorId, int amount) {
        if (amount < 0) throw new IllegalArgumentException("Damage amount cannot be negative");
        CombatantState current = combatant(actorId)
                .orElseThrow(() -> new IllegalArgumentException("Unknown combatant: " + actorId));
        return withCombatant(current.withCurrentHp(Math.max(0, current.currentHp() - amount)));
    }

    public CombatState heal(String actorId, int amount) {
        if (amount < 0) throw new IllegalArgumentException("Heal amount cannot be negative");
        CombatantState current = combatant(actorId)
                .orElseThrow(() -> new IllegalArgumentException("Unknown combatant: " + actorId));
        return withCombatant(current.withCurrentHp(Math.min(current.maxHp(), current.currentHp() + amount)));
    }

    public CombatState addStatus(String actorId, String statusId) {
        CombatantState current = combatant(actorId)
                .orElseThrow(() -> new IllegalArgumentException("Unknown combatant: " + actorId));
        return withCombatant(current.addStatus(statusId));
    }

    public CombatState removeStatus(String actorId, String statusId) {
        CombatantState current = combatant(actorId)
                .orElseThrow(() -> new IllegalArgumentException("Unknown combatant: " + actorId));
        return withCombatant(current.removeStatus(statusId));
    }

    /** 推进到 turnOrder 下一人；轮完一圈时 roundNo + 1、elapsedMinutes + 1 并回到 0。 */
    public CombatState advanceTurn() {
        if (turnOrder.isEmpty()) return this;
        int next = activeTurnIndex + 1;
        if (next >= turnOrder.size()) {
            return new CombatState(encounterId, roundNo + 1, turnOrder, 0, combatants, elapsedMinutes + 1, revision, log);
        }
        return new CombatState(encounterId, roundNo, turnOrder, next, combatants, elapsedMinutes, revision, log);
    }

    public Map<String, Object> toMap() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("encounterId", encounterId);
        out.put("roundNo", roundNo);
        out.put("turnOrder", new ArrayList<>(turnOrder));
        out.put("activeTurnIndex", activeTurnIndex);
        List<Map<String, Object>> rows = new ArrayList<>();
        for (CombatantState combatant : combatants) if (combatant != null) rows.add(combatant.toMap());
        out.put("combatants", rows);
        out.put("elapsedMinutes", elapsedMinutes);
        out.put("revision", revision);
        List<Map<String, Object>> entries = new ArrayList<>();
        for (CombatLogEntry entry : log) if (entry != null) entries.add(entry.toMap());
        out.put("log", entries);
        return out;
    }

    public static CombatState fromMap(Map<?, ?> map) {
        if (map == null) return null;
        List<CombatantState> combatants = new ArrayList<>();
        if (map.get("combatants") instanceof Collection<?> rawCombatants) {
            for (Object item : rawCombatants) {
                if (item instanceof Map<?, ?> m) {
                    CombatantState state = CombatantState.fromMap(m);
                    if (state != null) combatants.add(state);
                }
            }
        }
        List<CombatLogEntry> log = new ArrayList<>();
        if (map.get("log") instanceof Collection<?> rawLog) {
            for (Object item : rawLog) {
                if (item instanceof Map<?, ?> m) {
                    CombatLogEntry entry = CombatLogEntry.fromMap(m);
                    if (entry != null) log.add(entry);
                }
            }
        }
        return new CombatState(
                asString(map.get("encounterId")),
                asInt(map.get("roundNo")),
                asStringList(map.get("turnOrder")),
                asInt(map.get("activeTurnIndex")),
                combatants,
                asInt(map.get("elapsedMinutes")),
                asLong(map.get("revision")),
                log
        );
    }

    private static List<String> copyStrings(List<String> values) {
        if (values == null || values.isEmpty()) return List.of();
        List<String> out = new ArrayList<>();
        for (String value : values) if (value != null && !value.isBlank()) out.add(value);
        return List.copyOf(out);
    }

    private static List<String> asStringList(Object raw) {
        if (!(raw instanceof Collection<?> c)) return List.of();
        List<String> out = new ArrayList<>();
        for (Object value : c) if (value != null) out.add(String.valueOf(value));
        return List.copyOf(out);
    }

    private static String asString(Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    private static int asInt(Object value) {
        if (value instanceof Number n) return n.intValue();
        if (value == null) return 0;
        try {
            return Integer.parseInt(String.valueOf(value).trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static long asLong(Object value) {
        if (value instanceof Number n) return n.longValue();
        if (value == null) return 0L;
        try {
            return Long.parseLong(String.valueOf(value).trim());
        } catch (NumberFormatException e) {
            return 0L;
        }
    }
}
