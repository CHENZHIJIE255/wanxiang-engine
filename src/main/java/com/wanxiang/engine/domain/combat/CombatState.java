package com.wanxiang.engine.domain.combat;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 战斗遭遇状态；内部 roundNo 独立于外层 turnNo，整场结束才提交外层故事回合。 */
public record CombatState(
        String encounterId,
        int roundNo,
        List<String> turnOrder,
        int activeTurnIndex,
        List<CombatantState> combatants,
        int elapsedMinutes
) {
    public CombatState {
        encounterId = encounterId == null ? "" : encounterId.trim();
        if (encounterId.isBlank()) throw new IllegalArgumentException("encounterId is required");
        if (roundNo < 0) throw new IllegalArgumentException("roundNo cannot be negative");
        turnOrder = copyStrings(turnOrder);
        if (turnOrder.isEmpty()) {
            if (activeTurnIndex != 0) throw new IllegalArgumentException("activeTurnIndex must be 0 when turnOrder is empty");
        } else if (activeTurnIndex < 0 || activeTurnIndex >= turnOrder.size()) {
            throw new IllegalArgumentException("activeTurnIndex out of range");
        }
        combatants = combatants == null ? List.of() : List.copyOf(combatants);
        if (elapsedMinutes < 0) throw new IllegalArgumentException("elapsedMinutes cannot be negative");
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
        return new CombatState(
                asString(map.get("encounterId")),
                asInt(map.get("roundNo")),
                asStringList(map.get("turnOrder")),
                asInt(map.get("activeTurnIndex")),
                combatants,
                asInt(map.get("elapsedMinutes"))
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
}
