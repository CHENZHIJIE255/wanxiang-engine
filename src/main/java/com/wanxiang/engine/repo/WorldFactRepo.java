package com.wanxiang.engine.repo;

import com.wanxiang.engine.entity.WorldFact;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WorldFactRepo extends JpaRepository<WorldFact, String> {
}
