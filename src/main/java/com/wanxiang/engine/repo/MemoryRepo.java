package com.wanxiang.engine.repo;

import com.wanxiang.engine.entity.Memory;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface MemoryRepo extends JpaRepository<Memory, String> {
    List<Memory> findByActorIdOrderBySalienceDesc(String actorId);

    /** subjectIds 使用逗号包围的规范格式（",c_xxx,"），因此 token 也必须是 ",c_xxx," */
    List<Memory> findByActorIdAndSubjectIdsContainingOrderBySalienceDesc(String actorId, String subjectToken);
}
