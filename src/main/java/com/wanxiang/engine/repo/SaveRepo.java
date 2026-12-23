package com.wanxiang.engine.repo;

import com.wanxiang.engine.entity.SaveState;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SaveRepo extends JpaRepository<SaveState, String> {
}
