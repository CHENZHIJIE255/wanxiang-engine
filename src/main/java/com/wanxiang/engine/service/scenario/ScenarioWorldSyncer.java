package com.wanxiang.engine.service.scenario;

import com.wanxiang.engine.domain.actor.Actor;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanxiang.engine.domain.shared.*;
import com.wanxiang.engine.domain.content.Template;
import com.wanxiang.engine.domain.content.Membership;
import com.wanxiang.engine.domain.content.OrgKnowledge;
import com.wanxiang.engine.domain.content.TextBlock;
import com.wanxiang.engine.domain.content.WorldFact;
import com.wanxiang.engine.scenario.ScenarioFileLimits;
import com.wanxiang.engine.scenario.ScenarioPackage;
import com.wanxiang.engine.scenario.TemplateDef;
import com.wanxiang.engine.scenario.WorldDef;
import com.wanxiang.engine.service.IdGen;
import com.wanxiang.engine.service.store.ActorStore;
import com.wanxiang.engine.service.store.FileStore;
import com.wanxiang.engine.service.store.ScenarioContentStore;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 剧本静态同步：世界地区/派系、组织成员与知识、世界事实、路人模板与文档文本块。 */
@Service
@RequiredArgsConstructor
class ScenarioWorldSyncer {

    private final ObjectMapper om;
    private final IdGen idGen;
    private final ActorStore actorStore;
    private final ScenarioContentStore contentStore;
    private final FileStore fileStore;

    void syncWorldActors(WorldDef world) {
        Set<String> regionIds = new LinkedHashSet<>();
        if (world.getRegions() != null) {
            for (WorldDef.RegionDef r : world.getRegions()) {
                String id = trim(r.getId());
                if (id.isEmpty()) continue;
                if (!regionIds.add(id)) throw new IllegalArgumentException("Duplicate world region ID: " + id);
                upsertWorldActor(ActorKind.REGION, id, r.getName(), toMap(r));
            }
        }
        Set<String> factionIds = new LinkedHashSet<>();
        if (world.getFactions() != null) {
            for (WorldDef.FactionDef f : world.getFactions()) {
                String id = trim(f.getId());
                if (id.isEmpty()) continue;
                if (!factionIds.add(id)) throw new IllegalArgumentException("Duplicate world faction ID: " + id);
                upsertWorldActor(ActorKind.FACTION, id, f.getName(), toMap(f));
            }
        }
        for (Actor actor : actorStore.findByKind(ActorKind.REGION)) {
            if (!regionIds.contains(actor.getId())) actorStore.delete(actor);
        }
        for (Actor actor : actorStore.findByKind(ActorKind.FACTION)) {
            if (!factionIds.contains(actor.getId())) actorStore.delete(actor);
        }
    }

    private void upsertWorldActor(ActorKind kind, String id, String name, Map<String, Object> data) {
        Actor actor = actorStore.findById(id).orElse(null);
        if (actor != null && actor.getKind() != kind) {
            throw new IllegalArgumentException("Actor ID conflict: " + id + " is already used by " + actor.getKind());
        }
        if (actor == null) {
            actor = Actor.builder().id(id).kind(kind).control(null).templates(new ArrayList<>()).build();
        }
        actor.setName(name == null || name.isBlank() ? id : name);
        actor.setData(data);
        actorStore.save(actor);
    }

    void syncMemberships(WorldDef world) {
        contentStore.deleteAllMemberships();
        contentStore.deleteAllOrgKnowledge();
        if (world.getMemberships() != null) {
            for (WorldDef.MembershipDef m : world.getMemberships()) {
                contentStore.saveMembership(Membership.builder().id(idGen.next("mb"))
                        .actorId(nz(m.getActorId())).orgId(nz(m.getOrgId()))
                        .role(nz(m.getRole())).clearance(m.getClearance())
                        .sinceDay(m.getSinceDay()).build());
            }
        }
        if (world.getOrgKnowledge() != null) {
            for (WorldDef.OrgKnowledgeDef k : world.getOrgKnowledge()) {
                contentStore.saveOrgKnowledge(OrgKnowledge.builder().id(idGen.next("ok"))
                        .orgId(nz(k.getOrgId())).factId(nz(k.getFactId()))
                        .minClearance(k.getMinClearance())
                        .source(k.getSource()).confidence(k.getConfidence()).build());
            }
        }
    }

    void syncFacts(WorldDef world) {
        Set<String> ids = new LinkedHashSet<>();
        if (world.getFacts() != null) {
            for (WorldDef.FactDef f : world.getFacts()) {
                String id = trim(f.getId());
                if (id.isEmpty()) continue;
                if (!ids.add(id)) throw new IllegalArgumentException("Duplicate world fact ID: " + id);
                WorldFact wf = contentStore.findWorldFactById(id).orElseGet(() -> WorldFact.builder().id(id).build());
                wf.setText(nz(f.getText()));
                wf.setLockedUntil(blankToNull(f.getLockedUntil()));
                String kw = "";
                if (f.getKeywords() != null) {
                    List<String> nonBlank = f.getKeywords().stream().filter(k -> k != null && !k.isBlank()).toList();
                    kw = String.join(",", nonBlank);
                }
                wf.setKeywords(kw.isBlank() ? null : kw);
                contentStore.saveWorldFact(wf);
            }
        }
        for (WorldFact wf : contentStore.findAllWorldFacts()) {
            if (!ids.contains(wf.getId())) contentStore.deleteWorldFact(wf);
        }
    }

    void syncTemplates(List<ScenarioPackage.TemplateEntry> templates) {
        Map<String, TemplateDef> byId = new LinkedHashMap<>();
        if (templates != null) {
            for (ScenarioPackage.TemplateEntry entry : templates) {
                TemplateDef t = entry.getTemplate();
                String id = trim(t.getId());
                if (id.isEmpty()) continue;
                if (byId.containsKey(id)) throw new IllegalArgumentException("Duplicate template ID: " + id);
                byId.put(id, t);
            }
        }
        for (Map.Entry<String, TemplateDef> e : byId.entrySet()) {
            TemplateDef t = e.getValue();
            Template tpl = contentStore.findTemplateById(e.getKey()).orElseGet(() -> Template.builder().id(e.getKey()).build());
            tpl.setName(t.getName() == null || t.getName().isBlank() ? e.getKey() : t.getName());
            tpl.setData(toMap(t.getData() == null ? new TemplateDef.TemplateData() : t.getData()));
            contentStore.saveTemplate(tpl);
        }
        for (Template tpl : contentStore.findAllTemplates()) {
            if (!byId.containsKey(tpl.getId())) contentStore.deleteTemplate(tpl);
        }
    }

    private record DocSpec(OwnerType type, String ownerId, String field, Path file) {}

    void syncDocs(Path root, WorldDef world) throws Exception {
        WorldDef.Docs docs = world.getDocs();
        List<DocSpec> specs = new ArrayList<>();
        if (docs != null) {
            if (notBlank(docs.getWorld())) {
                specs.add(new DocSpec(OwnerType.WORLD, "world", "overview", resolveInside(root, docs.getWorld())));
            }
            if (docs.getRegions() != null) {
                for (Map.Entry<String, String> e : docs.getRegions().entrySet()) {
                    if (notBlank(e.getValue())) specs.add(new DocSpec(OwnerType.REGION, e.getKey(), "lore", resolveInside(root, e.getValue())));
                }
            }
            if (docs.getFactions() != null) {
                for (Map.Entry<String, String> e : docs.getFactions().entrySet()) {
                    if (notBlank(e.getValue())) specs.add(new DocSpec(OwnerType.WORLD, e.getKey(), "lore", resolveInside(root, e.getValue())));
                }
            }
            if (docs.getItems() != null) {
                for (Map.Entry<String, String> e : docs.getItems().entrySet()) {
                    if (notBlank(e.getValue())) specs.add(new DocSpec(OwnerType.WORLD, "i_" + e.getKey(), "lore", resolveInside(root, e.getValue())));
                }
            }
        }
        Set<String> expected = new LinkedHashSet<>();
        for (DocSpec s : specs) expected.add(s.type + "|" + s.ownerId + "|" + s.field);
        for (TextBlock tb : contentStore.findAllTextBlocks()) {
            if (tb.getOwnerType() != OwnerType.WORLD && tb.getOwnerType() != OwnerType.REGION) continue;
            String key = tb.getOwnerType() + "|" + tb.getOwnerId() + "|" + tb.getField();
            if (!expected.contains(key)) contentStore.deleteTextBlock(tb);
        }
        for (DocSpec s : specs) {
            TextBlock existing = contentStore.findTextBlockByOwnerIdAndField(s.ownerId, s.field).orElse(null);
            if (!fileStore.isRegularFile(s.file)) {
                if (existing != null && (existing.getOwnerType() == OwnerType.WORLD || existing.getOwnerType() == OwnerType.REGION)) {
                    contentStore.deleteTextBlock(existing);
                }
                continue;
            }
            String content = ScenarioFileLimits.readText(fileStore, s.file, "scenario doc " + s.file.getFileName());
            TextBlock tb = existing != null ? existing
                    : TextBlock.builder().id(idGen.next("tb")).ownerType(s.type).ownerId(s.ownerId).field(s.field).gmOnly(false).build();
            tb.setOwnerType(s.type);
            tb.setContent(content);
            contentStore.saveTextBlock(tb);
        }
    }

    private Path resolveInside(Path root, String relative) {
        Path base = root.toAbsolutePath().normalize();
        Path p = base.resolve(relative == null ? "" : relative).normalize();
        if (!p.startsWith(base)) throw new IllegalArgumentException("Scenario file path escapes the scenario root: " + relative);
        return p;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> toMap(Object bean) {
        if (bean == null) return new LinkedHashMap<>();
        return om.convertValue(bean, om.getTypeFactory().constructMapType(LinkedHashMap.class, String.class, Object.class));
    }

    private static String trim(String s) {
        return s == null ? "" : s.trim();
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }

    private static boolean notBlank(String s) {
        return s != null && !s.isBlank();
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s;
    }
}
