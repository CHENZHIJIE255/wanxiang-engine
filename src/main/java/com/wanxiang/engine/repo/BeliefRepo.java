package com.wanxiang.engine.repo;

import com.wanxiang.engine.entity.Belief;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface BeliefRepo extends JpaRepository<Belief, String> {
    List<Belief> findByHolderId(String holderId);
}
