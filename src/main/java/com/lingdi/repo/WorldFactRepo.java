package com.lingdi.repo;

import com.lingdi.entity.WorldFact;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WorldFactRepo extends JpaRepository<WorldFact, String> {
}
