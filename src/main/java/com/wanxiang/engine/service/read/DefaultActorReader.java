package com.wanxiang.engine.service.read;

import com.wanxiang.engine.domain.actor.Actor;
import com.wanxiang.engine.domain.shared.ActorKind;
import com.wanxiang.engine.service.ActorMentionResolver;
import com.wanxiang.engine.service.state.ActorData;
import com.wanxiang.engine.service.store.ActorStore;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

/** ActorReader 默认实现：通过 ActorStore 读取领域 Actor 并在边界处转换为独立 ActorView 快照。 */
@Service
@RequiredArgsConstructor
public class DefaultActorReader implements ActorReader {

    private final ActorStore actorStore;

    @Override
    public Optional<ActorView> find(String idOrName) {
        if (idOrName == null || idOrName.isBlank()) return Optional.empty();
        String key = idOrName.trim();
        Optional<Actor> found = actorStore.findById(key);
        if (found.isEmpty()) found = actorStore.findByName(key);
        if (found.isPresent()) return found.map(this::toView);
        List<Actor> all = actorStore.findAll();
        for (Actor actor : all) {
            if (matchesAlias(actor, key)) return Optional.of(toView(actor));
        }
        // 规范名简称/前缀唯一匹配（如 "迈尔" -> "赫伯特·迈尔"）；多候选不猜，避免误合并
        if (key.length() >= 2) {
            Actor matched = null;
            for (Actor actor : all) {
                if (actor.getKind() != null && actor.getKind() != ActorKind.INDIVIDUAL) continue;
                String name = actor.getName();
                if (name == null || name.length() <= key.length()) continue;
                if (name.endsWith(key) || name.startsWith(key)) {
                    if (matched != null) return Optional.empty();
                    matched = actor;
                }
            }
            if (matched != null) return Optional.of(toView(matched));
        }
        return Optional.empty();
    }

    @Override
    public List<ActorView> allIndividuals() {
        return actorStore.findByKind(ActorKind.INDIVIDUAL).stream().map(this::toView).toList();
    }

    @Override
    public List<ActorView> regions() {
        return actorStore.findByKind(ActorKind.REGION).stream().map(this::toView).toList();
    }

    @Override
    public List<ActorView> factions() {
        return actorStore.findByKind(ActorKind.FACTION).stream().map(this::toView).toList();
    }

    @Override
    public long count() {
        return actorStore.count();
    }

    @Override
    public boolean existsById(String id) {
        return id != null && !id.isBlank() && actorStore.existsById(id);
    }

    @Override
    public List<ActorView> all() {
        return actorStore.findAll().stream().map(this::toView).toList();
    }

    private boolean matchesAlias(Actor actor, String key) {
        return ActorMentionResolver.knownNames(actor).contains(key.toLowerCase(Locale.ROOT));
    }

    private ActorView toView(Actor actor) {
        return new ActorView(actor.getId(), actor.getKind(), actor.getControl(), actor.getName(),
                ActorData.snapshot(actor.getData()));
    }
}
