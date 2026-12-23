package com.lingdi.repo;

import com.lingdi.entity.SaveState;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SaveRepo extends JpaRepository<SaveState, String> {
}
