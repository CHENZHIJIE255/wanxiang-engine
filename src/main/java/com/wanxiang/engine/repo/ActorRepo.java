package com.wanxiang.engine.repo;

import com.wanxiang.engine.entity.Actor;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ActorRepo extends JpaRepository<Actor, String> {
    List<Actor> findByKind(com.wanxiang.engine.entity.ActorKind kind);
    Optional<Actor> findByName(String name);
}
