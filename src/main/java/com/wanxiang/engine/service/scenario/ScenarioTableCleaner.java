package com.wanxiang.engine.service.scenario;

import com.wanxiang.engine.repo.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** 完整导入/重载剧本前清空全部剧本与运行时数据表。 */
@Service
@RequiredArgsConstructor
class ScenarioTableCleaner {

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

    void deleteAllTables() {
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
