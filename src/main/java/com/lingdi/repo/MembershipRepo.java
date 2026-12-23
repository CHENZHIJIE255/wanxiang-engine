package com.lingdi.repo;

import com.lingdi.entity.Membership;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface MembershipRepo extends JpaRepository<Membership, String> {
    List<Membership> findByActorId(String actorId);
}
