package com.wanxiang.engine.adapter.persistence;

import com.wanxiang.engine.entity.Membership;
import com.wanxiang.engine.entity.OrgKnowledge;
import com.wanxiang.engine.entity.Template;
import com.wanxiang.engine.entity.TextBlock;
import com.wanxiang.engine.entity.WorldFact;
import com.wanxiang.engine.repo.MembershipRepo;
import com.wanxiang.engine.repo.OrgKnowledgeRepo;
import com.wanxiang.engine.repo.TemplateRepo;
import com.wanxiang.engine.repo.TextBlockRepo;
import com.wanxiang.engine.repo.WorldFactRepo;
import com.wanxiang.engine.service.store.ScenarioContentStore;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;

/** ScenarioContentStore 的 JPA 适配器。 */
@Component
@RequiredArgsConstructor
public class JpaScenarioContentStore implements ScenarioContentStore {

    private final TemplateRepo templateRepo;
    private final MembershipRepo membershipRepo;
    private final OrgKnowledgeRepo orgKnowledgeRepo;
    private final WorldFactRepo worldFactRepo;
    private final TextBlockRepo textBlockRepo;

    @Override
    public Optional<Template> findTemplateById(String id) {
        if (id == null || id.isBlank()) return Optional.empty();
        return templateRepo.findById(id);
    }

    @Override
    public List<Template> findAllTemplates() {
        return templateRepo.findAll();
    }

    @Override
    public Template saveTemplate(Template template) {
        return templateRepo.save(template);
    }

    @Override
    public void deleteTemplate(Template template) {
        templateRepo.delete(template);
    }

    @Override
    public void deleteAllTemplates() {
        templateRepo.deleteAll();
    }

    @Override
    public List<Membership> findMembershipsByActorId(String actorId) {
        if (actorId == null || actorId.isBlank()) return List.of();
        return membershipRepo.findByActorId(actorId);
    }

    @Override
    public Membership saveMembership(Membership membership) {
        return membershipRepo.save(membership);
    }

    @Override
    public void deleteAllMemberships() {
        membershipRepo.deleteAll();
    }

    @Override
    public List<OrgKnowledge> findOrgKnowledgeByOrgIdAndMinClearanceLessThanEqual(String orgId, int clearance) {
        if (orgId == null || orgId.isBlank()) return List.of();
        return orgKnowledgeRepo.findByOrgIdAndMinClearanceLessThanEqual(orgId, clearance);
    }

    @Override
    public OrgKnowledge saveOrgKnowledge(OrgKnowledge knowledge) {
        return orgKnowledgeRepo.save(knowledge);
    }

    @Override
    public void deleteAllOrgKnowledge() {
        orgKnowledgeRepo.deleteAll();
    }

    @Override
    public Optional<WorldFact> findWorldFactById(String id) {
        if (id == null || id.isBlank()) return Optional.empty();
        return worldFactRepo.findById(id);
    }

    @Override
    public List<WorldFact> findAllWorldFacts() {
        return worldFactRepo.findAll();
    }

    @Override
    public WorldFact saveWorldFact(WorldFact fact) {
        return worldFactRepo.save(fact);
    }

    @Override
    public void deleteWorldFact(WorldFact fact) {
        worldFactRepo.delete(fact);
    }

    @Override
    public void deleteAllWorldFacts() {
        worldFactRepo.deleteAll();
    }

    @Override
    public Optional<TextBlock> findTextBlockByOwnerIdAndField(String ownerId, String field) {
        if (ownerId == null || field == null) return Optional.empty();
        return textBlockRepo.findByOwnerIdAndField(ownerId, field);
    }

    @Override
    public List<TextBlock> findAllTextBlocks() {
        return textBlockRepo.findAll();
    }

    @Override
    public TextBlock saveTextBlock(TextBlock block) {
        return textBlockRepo.save(block);
    }

    @Override
    public void deleteTextBlock(TextBlock block) {
        textBlockRepo.delete(block);
    }

    @Override
    public void deleteAllTextBlocks() {
        textBlockRepo.deleteAll();
    }
}
