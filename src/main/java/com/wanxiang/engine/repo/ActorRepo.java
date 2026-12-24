package com.wanxiang.engine.repo;

import com.wanxiang.engine.adapter.persistence.entity.ActorEntity;
import com.wanxiang.engine.domain.shared.ActorKind;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ActorRepo extends JpaRepository<ActorEntity, String> {
    List<ActorEntity> findByKind(ActorKind kind);

    Optional<ActorEntity> findByName(String name);
}
