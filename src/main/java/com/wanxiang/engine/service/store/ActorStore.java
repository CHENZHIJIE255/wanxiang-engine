package com.wanxiang.engine.service.store;

import com.wanxiang.engine.domain.actor.Actor;
import com.wanxiang.engine.domain.shared.ActorKind;

import java.util.List;
import java.util.Optional;

/** 角色写路径端口：读出的 Actor 是独立领域副本，修改后必须显式 save；JPA 版本冲突由适配器检查。 */
public interface ActorStore {

    Optional<Actor> findById(String id);

    Optional<Actor> findByName(String name);

    List<Actor> findByKind(ActorKind kind);

    List<Actor> findAll();

    Actor save(Actor actor);

    List<Actor> saveAll(List<Actor> actors);

    void delete(Actor actor);

    void deleteById(String id);

    boolean existsById(String id);

    long count();

    void deleteAll();

    void flush();
}
