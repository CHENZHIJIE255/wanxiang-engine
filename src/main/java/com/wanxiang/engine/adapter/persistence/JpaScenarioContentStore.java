package com.wanxiang.engine.adapter.persistence;

import com.wanxiang.engine.domain.content.Membership;
import com.wanxiang.engine.domain.content.OrgKnowledge;
import com.wanxiang.engine.domain.content.Template;
import com.wanxiang.engine.domain.content.TextBlock;
import com.wanxiang.engine.domain.content.WorldFact;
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

/** ScenarioContentStore 的 JPA 适配器：五类静态内容均映射为领域模型。 */
@Component
@RequiredArgsConstructor
public class JpaScenarioContentStore implements ScenarioContentStore {

    private final TemplateRepo templateRepo;
    private final MembershipRepo membershipRepo;
    private final OrgKnowledgeRepo orgKnowledgeRepo;
    private final WorldFactRepo worldFactRepo;
    private final TextBlockRepo textBlockRepo;
    private final TemplateMapper templateMapper;
    private final MembershipMapper membershipMapper;
    private final OrgKnowledgeMapper orgKnowledgeMapper;
    private final WorldFactMapper worldFactMapper;
    private final TextBlockMapper textBlockMapper;

    @Override
    public Optional<Template> findTemplateById(String id) {
        if (id == null || id.isBlank()) return Optional.empty();
        return templateRepo.findById(id).map(templateMapper::toDomain);
    }

    @Override
    public List<Template> findAllTemplates() {
        return templateRepo.findAll().stream().map(templateMapper::toDomain).toList();
    }

    @Override
    public Template saveTemplate(Template template) {
        return templateMapper.toDomain(templateRepo.save(templateMapper.toEntity(template)));
    }

    @Override
    public void deleteTemplate(Template template) {
        if (template == null || template.getId() == null) return;
        templateRepo.findById(template.getId()).ifPresent(templateRepo::delete);
    }

    @Override
    public void deleteAllTemplates() {
        templateRepo.deleteAll();
    }

    @Override
    public List<Membership> findMembershipsByActorId(String actorId) {
        if (actorId == null || actorId.isBlank()) return List.of();
        return membershipRepo.findByActorId(actorId).stream().map(membershipMapper::toDomain).toList();
    }

    @Override
    public Membership saveMembership(Membership membership) {
        return membershipMapper.toDomain(membershipRepo.save(membershipMapper.toEntity(membership)));
    }

    @Override
    public void deleteMembership(Membership membership) {
        if (membership == null || membership.getId() == null) return;
        membershipRepo.findById(membership.getId()).ifPresent(membershipRepo::delete);
    }

    @Override
    public void deleteAllMemberships() {
        membershipRepo.deleteAll();
    }

    @Override
    public List<OrgKnowledge> findOrgKnowledgeByOrgIdAndMinClearanceLessThanEqual(String orgId, int clearance) {
        if (orgId == null || orgId.isBlank()) return List.of();
        return orgKnowledgeRepo.findByOrgIdAndMinClearanceLessThanEqual(orgId, clearance)
                .stream().map(orgKnowledgeMapper::toDomain).toList();
    }

    @Override
    public OrgKnowledge saveOrgKnowledge(OrgKnowledge knowledge) {
        return orgKnowledgeMapper.toDomain(orgKnowledgeRepo.save(orgKnowledgeMapper.toEntity(knowledge)));
    }

    @Override
    public void deleteAllOrgKnowledge() {
        orgKnowledgeRepo.deleteAll();
    }

    @Override
    public Optional<WorldFact> findWorldFactById(String id) {
        if (id == null || id.isBlank()) return Optional.empty();
        return worldFactRepo.findById(id).map(worldFactMapper::toDomain);
    }

    @Override
    public List<WorldFact> findAllWorldFacts() {
        return worldFactRepo.findAll().stream().map(worldFactMapper::toDomain).toList();
    }

    @Override
    public WorldFact saveWorldFact(WorldFact fact) {
        return worldFactMapper.toDomain(worldFactRepo.save(worldFactMapper.toEntity(fact)));
    }

    @Override
    public void deleteWorldFact(WorldFact fact) {
        if (fact == null || fact.getId() == null) return;
        worldFactRepo.findById(fact.getId()).ifPresent(worldFactRepo::delete);
    }

    @Override
    public void deleteAllWorldFacts() {
        worldFactRepo.deleteAll();
    }

    @Override
    public Optional<TextBlock> findTextBlockByOwnerIdAndField(String ownerId, String field) {
        if (ownerId == null || field == null) return Optional.empty();
        return textBlockRepo.findByOwnerIdAndField(ownerId, field).map(textBlockMapper::toDomain);
    }

    @Override
    public List<TextBlock> findAllTextBlocks() {
        return textBlockRepo.findAll().stream().map(textBlockMapper::toDomain).toList();
    }

    @Override
    public TextBlock saveTextBlock(TextBlock block) {
        return textBlockMapper.toDomain(textBlockRepo.save(textBlockMapper.toEntity(block)));
    }

    @Override
    public void deleteTextBlock(TextBlock block) {
        if (block == null || block.getId() == null) return;
        textBlockRepo.findById(block.getId()).ifPresent(textBlockRepo::delete);
    }

    @Override
    public void deleteAllTextBlocks() {
        textBlockRepo.deleteAll();
    }
}
