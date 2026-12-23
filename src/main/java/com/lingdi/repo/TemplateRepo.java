package com.lingdi.repo;

import com.lingdi.entity.Template;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TemplateRepo extends JpaRepository<Template, String> {
}
