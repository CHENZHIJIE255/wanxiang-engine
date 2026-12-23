package com.wanxiang.engine.service.read;

import com.wanxiang.engine.entity.Actor;
import com.wanxiang.engine.entity.ActorKind;
import com.wanxiang.engine.repo.ActorRepo;
import com.wanxiang.engine.service.state.ActorData;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;

/** ActorReader 默认实现：包装 ActorRepo 并在边界处转换为独立 ActorView 快照。 */
@Service
@RequiredArgsConstructor
public class DefaultActorReader implements ActorReader {

    private final ActorRepo actorRepo;

    @Override
    public Optional<ActorView> find(String idOrName) {
        if (idOrName == null || idOrName.isBlank()) return Optional.empty();
        String key = idOrName.trim();
        Optional<Actor> found = actorRepo.findById(key);
        if (found.isEmpty()) found = actorRepo.findByName(key);
        if (found.isEmpty()) {
            for (Actor actor : actorRepo.findAll()) {
                if (matchesAlias(actor, key)) {
                    found = Optional.of(actor);
                    break;
                }
            }
        }
        return found.map(this::toView);
    }

    @Override
    public List<ActorView> allIndividuals() {
        return actorRepo.findByKind(ActorKind.INDIVIDUAL).stream().map(this::toView).toList();
    }

    @Override
    public List<ActorView> regions() {
        return actorRepo.findByKind(ActorKind.REGION).stream().map(this::toView).toList();
    }

    @Override
    public List<ActorView> factions() {
        return actorRepo.findByKind(ActorKind.FACTION).stream().map(this::toView).toList();
    }

    @Override
    public long count() {
        return actorRepo.count();
    }

    @Override
    public boolean existsById(String id) {
        return id != null && !id.isBlank() && actorRepo.existsById(id);
    }

    @Override
    public List<ActorView> all() {
        return actorRepo.findAll().stream().map(this::toView).toList();
    }

    private boolean matchesAlias(Actor actor, String key) {
        ActorData data = ActorData.of(actor);
        if (!data.publicName().isBlank() && key.equalsIgnoreCase(data.publicName())) return true;
        for (String alias : data.aliases()) {
            if (alias != null && key.equalsIgnoreCase(alias.trim())) return true;
        }
        return false;
    }

    private ActorView toView(Actor actor) {
        return new ActorView(actor.getId(), actor.getKind(), actor.getControl(), actor.getName(),
                ActorData.snapshot(actor.getData()));
    }
}
