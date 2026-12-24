package com.wanxiang.engine.service.store;

import com.wanxiang.engine.entity.Actor;
import com.wanxiang.engine.entity.ActorKind;

import java.util.List;
import java.util.Optional;

/** 角色写路径端口：回合落库与同步写路径通过该端口读写角色。 */
public interface ActorStore {

    Optional<Actor> findById(String id);

    List<Actor> findByKind(ActorKind kind);

    List<Actor> findAll();

    Actor save(Actor actor);

    List<Actor> saveAll(List<Actor> actors);

    void delete(Actor actor);

    boolean existsById(String id);

    long count();

    void deleteAll();

    void flush();
}
