package com.wanxiang.engine.repo;

import com.wanxiang.engine.adapter.persistence.entity.TemplateEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TemplateRepo extends JpaRepository<TemplateEntity, String> {
}
