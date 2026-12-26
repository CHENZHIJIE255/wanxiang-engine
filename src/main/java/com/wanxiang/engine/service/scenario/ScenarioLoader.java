package com.wanxiang.engine.service.scenario;

import com.wanxiang.engine.domain.state.SaveState;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanxiang.engine.domain.actor.Actor;
import com.wanxiang.engine.domain.combat.ActionDef;
import com.wanxiang.engine.scenario.CombatActionDef;
import com.wanxiang.engine.scenario.ScenarioManifest;
import com.wanxiang.engine.service.combat.CombatActionCatalog;
import com.wanxiang.engine.service.combat.CombatActionCompiler;
import com.wanxiang.engine.scenario.ScenarioPackage;
import com.wanxiang.engine.service.store.ActorStore;
import com.wanxiang.engine.service.store.ArcStore;
import com.wanxiang.engine.service.store.FileStore;
import com.wanxiang.engine.service.store.SaveStateStore;
import com.wanxiang.engine.service.store.ScenarioContentStore;
import com.wanxiang.engine.service.turn.TurnPipeline;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * 剧本包装载与静态同步编排：统一通过 ScenarioPackage（JavaBean 模型）读取，
 * 不再在各处硬编码 JsonNode.path("字段名")。
 *
 * - 启动已有存档 / 切换恢复存档 / 回滚后：syncStaticFrom 完整覆盖静态设定，保留运行时状态；
 * - 空库或 reloadFrom：清空后完整导入。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ScenarioLoader {

    private final ObjectMapper om;
    private final ActorStore actorStore;
    private final ArcStore arcStore;
    private final SaveStateStore saveStateStore;
    private final ScenarioContentStore contentStore;
    private final ScenarioWorldSyncer worldSyncer;
    private final ScenarioCharacterSyncer characterSyncer;
    private final ScenarioArcSyncer arcSyncer;
    private final ScenarioSaveInitializer saveInitializer;
    private final ScenarioTableCleaner tableCleaner;
    private final CombatActionCatalog combatActionCatalog;
    private final CombatActionCompiler combatActionCompiler;
    private final FileStore fileStore;

    /**
     * 启动时加载指定活动剧本：
     * - 数据库已有存档：完整同步静态设定并保留运行时状态；
     * - 空库/无存档：完整导入。
     *
     * @return true 表示本次是全新导入，false 表示沿用数据库里的现有存档
     */
    @Transactional(rollbackFor = Exception.class)
    public boolean startupLoad(Path root) throws Exception {
        if (!fileStore.isDirectory(root)) {
            log.warn("剧本目录不存在：{}", root == null ? null : root.toAbsolutePath());
            return false;
        }
        if (actorStore.count() > 0 && saveStateStore.exists(TurnPipeline.SLOT)) {
            syncStaticFrom(root);
            log.info("已有数据：已按当前剧本文件完整同步静态设定（保留存档运行时状态）");
            return false;
        }
        clearAndLoad(root);
        return true;
    }

    /**
     * 完整同步剧本静态设定到当前数据库，同时保留存档运行时状态：
     * - 世界地区/派系、组织成员/组织知识、世界事实、模板、世界文档：新增/更新/删除；
     * - 角色：新增/更新静态字段/删除已移除的固定角色，保留 relations/impressions/临时角色；
     * - 支线/节点/线索：新增/更新/删除，保留 arc.status 与 clue.unlocked；
     * - 存档清单：scenarioKey/party/entry/scenarioName/anchors/eventReactions/initialBeliefs。
     *
     * 用于：启动沿用已有存档、切换剧本恢复存档后覆盖最新静态文件、回滚后覆盖最新静态文件。
     */
    @Transactional(rollbackFor = Exception.class)
    public void syncStaticFrom(Path root) throws Exception {
        if (root == null || !fileStore.isDirectory(root)) throw new IllegalArgumentException("Scenario directory does not exist: " + root);
        if (!fileStore.isRegularFile(root.resolve("scenario.json"))) throw new IllegalArgumentException("Missing scenario.json: " + root);
        if (!fileStore.isRegularFile(root.resolve("world/world.json"))) throw new IllegalArgumentException("Missing world/world.json: " + root);
        ScenarioPackage pkg = ScenarioPackage.read(fileStore, root, om);
        syncStatic(pkg);
        saveInitializer.syncSaveManifest(pkg);
        warnMissingTemplateRefs();
    }

    /** 运行时切换/导入剧本：清空全部剧本/存档/动态表，再从目标目录完整导入 */
    @Transactional(rollbackFor = Exception.class)
    public String reloadFrom(Path root) throws Exception {
        if (root == null || !fileStore.isDirectory(root)) throw new IllegalArgumentException("Scenario directory does not exist: " + root);
        clearAndLoad(root);
        return ScenarioPackage.readManifest(fileStore, root.toAbsolutePath().normalize(), om).getName();
    }

    private void clearAndLoad(Path root) throws Exception {
        ScenarioPackage pkg = ScenarioPackage.read(fileStore, root, om);
        tableCleaner.deleteAllTables();
        loadFresh(pkg);
    }

    private void syncStatic(ScenarioPackage pkg) throws Exception {
        worldSyncer.syncWorldActors(pkg.getWorld());
        worldSyncer.syncMemberships(pkg.getWorld());
        worldSyncer.syncFacts(pkg.getWorld());
        worldSyncer.syncTemplates(pkg.getTemplates());
        worldSyncer.syncDocs(pkg.getRoot(), pkg.getWorld());
        characterSyncer.syncCharacters(pkg.getCharacters());
        arcSyncer.syncArcs(pkg.getArcs());
        syncCombatActions(pkg);
    }

    private void syncCombatActions(ScenarioPackage pkg) {
        List<ActionDef> compiled = new ArrayList<>();
        List<CombatActionDef> defs = pkg.getManifest().getCombatActions();
        if (defs != null) {
            for (CombatActionDef def : defs) compiled.add(combatActionCompiler.compile(def));
        }
        combatActionCatalog.loadScenarioActions(compiled);
    }

    private void loadFresh(ScenarioPackage pkg) throws Exception {
        syncStatic(pkg);
        saveInitializer.createInitialSave(pkg);
        warnMissingTemplateRefs();
        log.info("剧本导入完成：{}（{} 个角色，{} 个支线节点）",
                pkg.getManifest().getName(), actorStore.count(), arcStore.countNodes());
    }

    private void warnMissingTemplateRefs() {
        for (Actor actor : actorStore.findAll()) {
            if (actor.getTemplates() == null) continue;
            for (String id : actor.getTemplates()) {
                if (id != null && !id.isBlank() && contentStore.findTemplateById(id).isEmpty()) {
                    log.warn("角色「{}」({}) 引用了不存在的模板：{}（将忽略该模板）", actor.getName(), actor.getId(), id);
                }
            }
        }
    }
}
