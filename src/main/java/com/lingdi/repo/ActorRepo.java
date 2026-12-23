package com.lingdi.repo;

import com.lingdi.entity.Actor;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ActorRepo extends JpaRepository<Actor, String> {
    List<Actor> findByKind(com.lingdi.entity.ActorKind kind);
    Optional<Actor> findByName(String name);
}
