package com.lingdi.repo;

import com.lingdi.entity.ArcClue;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ArcClueRepo extends JpaRepository<ArcClue, String> {
    List<ArcClue> findByArcId(String arcId);
}
