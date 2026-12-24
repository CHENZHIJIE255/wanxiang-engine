package com.wanxiang.engine.service.store;

import com.wanxiang.engine.domain.content.Membership;
import com.wanxiang.engine.domain.content.OrgKnowledge;
import com.wanxiang.engine.domain.content.Template;
import com.wanxiang.engine.domain.content.TextBlock;
import com.wanxiang.engine.domain.content.WorldFact;

import java.util.List;
import java.util.Optional;

/** 剧本静态内容持久化端口：模板、组织成员/知识、世界事实与文档文本块。 */
public interface ScenarioContentStore {

    Optional<Template> findTemplateById(String id);

    List<Template> findAllTemplates();

    Template saveTemplate(Template template);

    void deleteTemplate(Template template);

    void deleteAllTemplates();

    List<Membership> findMembershipsByActorId(String actorId);

    Membership saveMembership(Membership membership);

    void deleteMembership(Membership membership);

    void deleteAllMemberships();

    List<OrgKnowledge> findOrgKnowledgeByOrgIdAndMinClearanceLessThanEqual(String orgId, int clearance);

    OrgKnowledge saveOrgKnowledge(OrgKnowledge knowledge);

    void deleteAllOrgKnowledge();

    Optional<WorldFact> findWorldFactById(String id);

    List<WorldFact> findAllWorldFacts();

    WorldFact saveWorldFact(WorldFact fact);

    void deleteWorldFact(WorldFact fact);

    void deleteAllWorldFacts();

    Optional<TextBlock> findTextBlockByOwnerIdAndField(String ownerId, String field);

    List<TextBlock> findAllTextBlocks();

    TextBlock saveTextBlock(TextBlock block);

    void deleteTextBlock(TextBlock block);

    void deleteAllTextBlocks();
}
