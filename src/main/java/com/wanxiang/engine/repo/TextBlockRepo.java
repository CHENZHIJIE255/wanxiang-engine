package com.wanxiang.engine.repo;

import com.wanxiang.engine.adapter.persistence.entity.TextBlockEntity;
import com.wanxiang.engine.domain.shared.OwnerType;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface TextBlockRepo extends JpaRepository<TextBlockEntity, String> {
    List<TextBlockEntity> findByOwnerTypeAndOwnerId(OwnerType ownerType, String ownerId);
    Optional<TextBlockEntity> findByOwnerIdAndField(String ownerId, String field);
}
