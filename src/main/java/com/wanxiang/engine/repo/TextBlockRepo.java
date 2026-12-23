package com.wanxiang.engine.repo;

import com.wanxiang.engine.entity.TextBlock;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface TextBlockRepo extends JpaRepository<TextBlock, String> {
    List<TextBlock> findByOwnerTypeAndOwnerId(com.wanxiang.engine.entity.OwnerType ownerType, String ownerId);
    Optional<TextBlock> findByOwnerIdAndField(String ownerId, String field);
}
