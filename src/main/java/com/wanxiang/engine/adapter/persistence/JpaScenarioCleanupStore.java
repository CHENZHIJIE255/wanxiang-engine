package com.wanxiang.engine.adapter.persistence;

import com.wanxiang.engine.repo.ActorRepo;
import com.wanxiang.engine.repo.ArcClueRepo;
import com.wanxiang.engine.repo.ArcNodeRepo;
import com.wanxiang.engine.repo.ArcRepo;
import com.wanxiang.engine.repo.AttitudeRepo;
import com.wanxiang.engine.repo.BeliefRepo;
import com.wanxiang.engine.repo.EventActorRepo;
import com.wanxiang.engine.repo.EventRepo;
import com.wanxiang.engine.repo.MembershipRepo;
import com.wanxiang.engine.repo.MemoryRepo;
import com.wanxiang.engine.repo.OrgKnowledgeRepo;
import com.wanxiang.engine.repo.SaveRepo;
import com.wanxiang.engine.repo.TemplateRepo;
import com.wanxiang.engine.repo.TextBlockRepo;
import com.wanxiang.engine.repo.ThreadRepo;
import com.wanxiang.engine.repo.WorldFactRepo;
import com.wanxiang.engine.service.store.ScenarioCleanupStore;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** ScenarioCleanupStore 的 JPA 适配器：保持原有删除顺序并 flush 事件/角色表。 */
@Component
@RequiredArgsConstructor
public class JpaScenarioCleanupStore implements ScenarioCleanupStore {

    private final ActorRepo actorRepo;
    private final BeliefRepo beliefRepo;
    private final MembershipRepo membershipRepo;
    private final ArcRepo arcRepo;
    private final ArcNodeRepo arcNodeRepo;
    private final ArcClueRepo arcClueRepo;
    private final TextBlockRepo textBlockRepo;
    private final WorldFactRepo worldFactRepo;
    private final SaveRepo saveRepo;
    private final OrgKnowledgeRepo orgKnowledgeRepo;
    private final TemplateRepo templateRepo;
    private final EventRepo eventRepo;
    private final EventActorRepo eventActorRepo;
    private final MemoryRepo memoryRepo;
    private final AttitudeRepo attitudeRepo;
    private final ThreadRepo threadRepo;

    @Override
    public void deleteAllScenarioAndRuntimeData() {
        eventActorRepo.deleteAll();
        memoryRepo.deleteAll();
        eventRepo.deleteAll();
        attitudeRepo.deleteAll();
        threadRepo.deleteAll();
        saveRepo.deleteAll();
        arcClueRepo.deleteAll();
        arcNodeRepo.deleteAll();
        arcRepo.deleteAll();
        beliefRepo.deleteAll();
        membershipRepo.deleteAll();
        orgKnowledgeRepo.deleteAll();
        worldFactRepo.deleteAll();
        textBlockRepo.deleteAll();
        templateRepo.deleteAll();
        actorRepo.deleteAll();
        eventRepo.flush();
        actorRepo.flush();
    }
}
