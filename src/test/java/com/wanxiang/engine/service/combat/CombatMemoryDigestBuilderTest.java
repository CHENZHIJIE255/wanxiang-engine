package com.wanxiang.engine.service.combat;

import com.wanxiang.engine.domain.actor.Actor;
import com.wanxiang.engine.domain.combat.CombatCheckOutcome;
import com.wanxiang.engine.domain.combat.CombatIntent;
import com.wanxiang.engine.domain.combat.CombatLogEntry;
import com.wanxiang.engine.domain.combat.CombatLogKind;
import com.wanxiang.engine.domain.combat.CombatOutcome;
import com.wanxiang.engine.domain.combat.CombatState;
import com.wanxiang.engine.domain.combat.CombatVitals;
import com.wanxiang.engine.domain.combat.CombatantState;
import com.wanxiang.engine.domain.shared.ActorKind;
import com.wanxiang.engine.domain.shared.Control;
import com.wanxiang.engine.service.store.ActorStore;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class CombatMemoryDigestBuilderTest {

    private static Actor actor(String id, String name, Control control) {
        return Actor.builder().id(id).name(name).kind(ActorKind.INDIVIDUAL).control(control)
                .data(new LinkedHashMap<>()).build();
    }

    @Test
    void buildsObserverScopedDigestsForAiCombatantsOnly() {
        Actor hero = actor("c_hero", "沈砚", Control.PLAYER);
        Actor ally = actor("c_ally", "阿岚", Control.AI);
        Actor enemy = actor("c_enemy", "敌人", Control.AI);
        Map<String, Actor> actors = Map.of("c_hero", hero, "c_ally", ally, "c_enemy", enemy);
        ActorStore store = mock(ActorStore.class);
        when(store.findById(anyString())).thenAnswer(inv -> Optional.ofNullable(actors.get(inv.getArgument(0))));

        CombatIntent enemyIntent = new CombatIntent("basic_attack", "基础攻击", List.of("c_hero"), "反击");
        CombatIntent heroIntent = new CombatIntent("basic_attack", "基础攻击", List.of("c_enemy"), "压制");
        CombatState state = new CombatState("enc_2", 2, List.of("c_hero", "c_ally", "c_enemy"), 0,
                List.of(
                        new CombatantState("c_hero", "沈砚", "allies", 10, 10, List.of()),
                        new CombatantState("c_ally", "阿岚", "allies", 1, 10, List.of("focused")),
                        new CombatantState("c_enemy", "敌人", "enemies", 0, 8, List.of("prone"))),
                2, 3L, List.of(
                new CombatLogEntry(2, CombatLogKind.ACTION, "c_hero", "c_enemy", 0, "basic_attack",
                        new CombatVitals(10, 10), null, heroIntent, null),
                new CombatLogEntry(2, CombatLogKind.CHECK, "c_hero", "c_enemy", 2, "detail",
                        new CombatVitals(10, 10), null, heroIntent,
                        new CombatCheckOutcome("attack", true, 14, 12, 2)),
                new CombatLogEntry(2, CombatLogKind.ACTION, "c_enemy", "c_hero", 0, "basic_attack",
                        new CombatVitals(4, 8), null, enemyIntent, null),
                new CombatLogEntry(2, CombatLogKind.CHECK, "c_enemy", "c_hero", -4, "detail",
                        new CombatVitals(4, 8), null, enemyIntent,
                        new CombatCheckOutcome("attack", false, 8, 12, -4)),
                new CombatLogEntry(2, CombatLogKind.HEAL, "c_ally", "c_hero", 5, "",
                        new CombatVitals(1, 10), new CombatVitals(5, 10)),
                new CombatLogEntry(2, CombatLogKind.DAMAGE, "c_hero", "c_enemy", 4, "",
                        new CombatVitals(10, 10), new CombatVitals(8, 8))));
        CombatOutcome outcome = new CombatOutcome("enc_2", "allies", List.of("allies"), List.of("enemies"),
                List.of("c_hero", "c_ally"), List.of("c_enemy"), 2, 2, 3L);

        List<CombatMemoryDigest> digests = new CombatMemoryDigestBuilder(store).buildAll(state, outcome);
        assertEquals(List.of("c_ally", "c_enemy"), digests.stream().map(CombatMemoryDigest::actorId).toList(),
                "只为 AI 参战者生成，玩家不生成 AI 主观记忆");

        CombatMemoryDigest allyDigest = digests.get(0);
        assertEquals("win", allyDigest.result());
        assertEquals("c_ally", allyDigest.actorId());
        assertEquals(1, allyDigest.finalVitals().currentHp());
        assertEquals(List.of("focused"), allyDigest.finalVitals().statusIds());
        assertEquals(List.of("敌人"), allyDigest.opponents());
        assertEquals(List.of("沈砚"), allyDigest.allies());
        assertTrue(allyDigest.highlights().stream()
                .anyMatch(h -> h.contains("你（当时 HP 1/10）治疗 沈砚（当时 HP 5/10）5 点生命")));
        assertEquals(List.of("c_ally", "c_hero", "c_enemy"), allyDigest.visibleActorIds());

        CombatMemoryDigest enemyDigest = digests.get(1);
        assertEquals("loss", enemyDigest.result());
        assertTrue(enemyDigest.relationFacts().stream()
                .anyMatch(f -> f.contains("沈砚 曾以你为目标 1 次（命中 1 次，造成 4 点伤害）")),
                enemyDigest.relationFacts().toString());
        assertTrue(enemyDigest.highlights().stream()
                .anyMatch(h -> h.contains("沈砚（当时 HP 10/10）对 你（当时 HP 8/8）造成 4 点伤害")));

        String zh = allyDigest.toPromptText(false);
        assertTrue(zh.contains("观察者角色 id：c_ally"));
        assertTrue(zh.contains("你的结果：win"));
        assertTrue(zh.contains("已确认关键经过："));
        String en = allyDigest.toPromptText(true);
        assertTrue(en.contains("Observer actor id: c_ally"));
        assertTrue(en.contains("Result for you: win"));
    }
}
