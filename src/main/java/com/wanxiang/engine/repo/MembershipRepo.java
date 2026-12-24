package com.wanxiang.engine.repo;

import com.wanxiang.engine.adapter.persistence.entity.MembershipEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface MembershipRepo extends JpaRepository<MembershipEntity, String> {
    List<MembershipEntity> findByActorId(String actorId);
}
