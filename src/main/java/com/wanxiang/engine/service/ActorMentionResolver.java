package com.wanxiang.engine.service;

import com.wanxiang.engine.entity.Actor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 统一的角色提及匹配器：大小写不敏感，合并 name / data.publicName / data.aliases /
 * data.publicInfo.publicName / data.publicInfo.aliases；单字名称不参与匹配，避免“林”这类误命中。
 * 按输入中的首次出现位置排序，供记忆预取与元数据标注复用。
 */
@Component
public class ActorMentionResolver {

    public static final int MIN_TOKEN_LENGTH = 2;

    public boolean mentions(String text, Actor actor) {
        return firstIndex(text, actor) >= 0;
    }

    /** 返回在 text 中出现的角色（按首次出现位置排序，同一角色只返回一次）。 */
    public List<Actor> mentionedActors(String text, Collection<Actor> actors) {
        if (text == null || text.isBlank() || actors == null || actors.isEmpty()) return List.of();
        String lower = text.toLowerCase(Locale.ROOT);
        List<Mention> found = new ArrayList<>();
        for (Actor actor : actors) {
            if (actor == null) continue;
            int index = firstIndexLower(lower, actor);
            if (index >= 0) found.add(new Mention(index, actor));
        }
        found.sort(Comparator.comparingInt(Mention::index)
                .thenComparing(m -> m.actor().getId() == null ? "" : m.actor().getId()));
        LinkedHashSet<Actor> unique = new LinkedHashSet<>();
        for (Mention m : found) unique.add(m.actor());
        return new ArrayList<>(unique);
    }

    /** 按输入出现顺序找第一个不是 excludeActorId 的被提及角色。 */
    public Actor firstMentioned(String text, Collection<Actor> actors, String excludeActorId) {
        for (Actor a : mentionedActors(text, actors)) {
            if (a.getId() == null || !a.getId().equals(excludeActorId)) return a;
        }
        return null;
    }

    public int firstIndex(String text, Actor actor) {
        if (text == null || text.isBlank() || actor == null) return -1;
        return firstIndexLower(text.toLowerCase(Locale.ROOT), actor);
    }

    private int firstIndexLower(String lower, Actor actor) {
        int best = Integer.MAX_VALUE;
        for (String token : knownNames(actor)) {
            if (token.length() < MIN_TOKEN_LENGTH) continue;
            int idx = lower.indexOf(token);
            if (idx >= 0 && idx < best) best = idx;
        }
        return best == Integer.MAX_VALUE ? -1 : best;
    }

    public static Set<String> knownNames(Actor actor) {
        LinkedHashSet<String> tokens = new LinkedHashSet<>();
        add(tokens, actor.getName());
        Map<String, Object> data = actor.getData();
        if (data == null) return tokens;
        add(tokens, data.get("publicName"));
        addList(tokens, data.get("aliases"));
        if (data.get("publicInfo") instanceof Map<?, ?> pi) {
            add(tokens, pi.get("publicName"));
            addList(tokens, pi.get("aliases"));
        }
        return tokens;
    }

    private static void addList(Set<String> tokens, Object raw) {
        if (raw instanceof Collection<?> list) {
            for (Object o : list) add(tokens, o);
        }
    }

    private static void add(Set<String> tokens, Object raw) {
        if (raw == null) return;
        String token = String.valueOf(raw).trim().toLowerCase(Locale.ROOT);
        if (token.length() >= MIN_TOKEN_LENGTH) tokens.add(token);
    }

    private record Mention(int index, Actor actor) {}
}
