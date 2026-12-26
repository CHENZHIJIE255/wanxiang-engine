package com.wanxiang.engine.service.combat;

import com.wanxiang.engine.domain.combat.CombatVitals;

import java.util.ArrayList;
import java.util.List;

/** 单个 AI 视角的只读战斗摘要（用于事务外生成主观记忆）；typed 数据，不包含原始 Map。 */
public record CombatMemoryDigest(
        String actorId,
        String actorName,
        String result,
        String encounterId,
        int rounds,
        int elapsedMinutes,
        CombatVitals finalVitals,
        List<String> opponents,
        List<String> allies,
        int damageDealt,
        int damageTaken,
        List<String> relationFacts,
        List<String> highlights,
        List<String> visibleActorIds
) {
    public CombatMemoryDigest {
        actorId = actorId == null ? "" : actorId.trim();
        actorName = actorName == null ? "" : actorName.trim();
        result = result == null ? "draw" : result.trim();
        encounterId = encounterId == null ? "" : encounterId.trim();
        opponents = opponents == null ? List.of() : List.copyOf(opponents);
        allies = allies == null ? List.of() : List.copyOf(allies);
        relationFacts = relationFacts == null ? List.of() : List.copyOf(relationFacts);
        highlights = highlights == null ? List.of() : List.copyOf(highlights);
        visibleActorIds = visibleActorIds == null ? List.of() : List.copyOf(visibleActorIds);
    }

    /** 生成给 LLM 的 user prompt；只包含本观察者可见的数据。 */
    public String toPromptText(boolean english) {
        StringBuilder sb = new StringBuilder();
        if (english) {
            sb.append("Observer actor id: ").append(actorId).append('\n');
            sb.append("Observer name: ").append(actorName).append('\n');
            sb.append("Encounter: ").append(encounterId).append(", rounds: ").append(rounds)
                    .append(", elapsed minutes: ").append(elapsedMinutes).append('\n');
            sb.append("Result for you: ").append(result).append('\n');
            if (finalVitals != null) {
                sb.append("Final HP: ").append(finalVitals.currentHp()).append('/').append(finalVitals.maxHp());
                if (!finalVitals.statusIds().isEmpty()) {
                    sb.append(", statuses: ").append(String.join(", ", finalVitals.statusIds()));
                }
                sb.append('\n');
            }
            sb.append("Opponents: ").append(join(opponents, "none")).append('\n');
            sb.append("Allies: ").append(join(allies, "none")).append('\n');
            sb.append("Damage dealt: ").append(damageDealt).append(", damage taken: ").append(damageTaken).append('\n');
            appendList(sb, "Relation facts:", relationFacts, "none");
            appendList(sb, "Confirmed highlights:", highlights, "none");
        } else {
            sb.append("观察者角色 id：").append(actorId).append('\n');
            sb.append("观察者称呼：").append(actorName).append('\n');
            sb.append("遭遇：").append(encounterId).append("，共 ").append(rounds)
                    .append(" 轮，耗时 ").append(elapsedMinutes).append(" 分钟\n");
            sb.append("你的结果：").append(result).append('\n');
            if (finalVitals != null) {
                sb.append("最终 HP：").append(finalVitals.currentHp()).append('/').append(finalVitals.maxHp());
                if (!finalVitals.statusIds().isEmpty()) {
                    sb.append("，状态：").append(String.join("、", finalVitals.statusIds()));
                }
                sb.append('\n');
            }
            sb.append("对手：").append(join(opponents, "无")).append('\n');
            sb.append("盟友：").append(join(allies, "无")).append('\n');
            sb.append("造成伤害：").append(damageDealt).append("，承受伤害：").append(damageTaken).append('\n');
            appendList(sb, "对手威胁/关系事实：", relationFacts, "无");
            appendList(sb, "已确认关键经过：", highlights, "无");
        }
        return sb.toString().trim();
    }

    private static void appendList(StringBuilder sb, String title, List<String> values, String empty) {
        sb.append(title).append('\n');
        if (values.isEmpty()) {
            sb.append("- ").append(empty).append('\n');
            return;
        }
        for (String value : values) sb.append("- ").append(value).append('\n');
    }

    private static String join(List<String> values, String empty) {
        return values.isEmpty() ? empty : String.join(", ", values);
    }

    public static Builder builder() {
        return new Builder();
    }

    public static final class Builder {
        private String actorId;
        private String actorName;
        private String result;
        private String encounterId;
        private int rounds;
        private int elapsedMinutes;
        private CombatVitals finalVitals;
        private List<String> opponents = new ArrayList<>();
        private List<String> allies = new ArrayList<>();
        private int damageDealt;
        private int damageTaken;
        private List<String> relationFacts = new ArrayList<>();
        private List<String> highlights = new ArrayList<>();
        private List<String> visibleActorIds = new ArrayList<>();

        public Builder actor(String id, String name) { this.actorId = id; this.actorName = name; return this; }
        public Builder result(String value) { this.result = value; return this; }
        public Builder encounter(String id, int rounds, int elapsedMinutes) {
            this.encounterId = id; this.rounds = rounds; this.elapsedMinutes = elapsedMinutes; return this;
        }
        public Builder finalVitals(CombatVitals value) { this.finalVitals = value; return this; }
        public Builder opponents(List<String> values) { this.opponents = values == null ? List.of() : new ArrayList<>(values); return this; }
        public Builder allies(List<String> values) { this.allies = values == null ? List.of() : new ArrayList<>(values); return this; }
        public Builder damage(int dealt, int taken) { this.damageDealt = dealt; this.damageTaken = taken; return this; }
        public Builder relationFacts(List<String> values) { this.relationFacts = values == null ? List.of() : new ArrayList<>(values); return this; }
        public Builder highlights(List<String> values) { this.highlights = values == null ? List.of() : new ArrayList<>(values); return this; }
        public Builder visibleActorIds(List<String> values) { this.visibleActorIds = values == null ? List.of() : new ArrayList<>(values); return this; }

        public CombatMemoryDigest build() {
            return new CombatMemoryDigest(actorId, actorName, result, encounterId, rounds, elapsedMinutes,
                    finalVitals, opponents, allies, damageDealt, damageTaken, relationFacts, highlights, visibleActorIds);
        }
    }
}
