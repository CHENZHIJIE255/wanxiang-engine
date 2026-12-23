package com.wanxiang.engine.repo;

import com.wanxiang.engine.entity.ThreadItem;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ThreadRepo extends JpaRepository<ThreadItem, String> {
    List<ThreadItem> findByStatus(String status);
}
