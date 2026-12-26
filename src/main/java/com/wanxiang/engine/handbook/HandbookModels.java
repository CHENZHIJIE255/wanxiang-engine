package com.wanxiang.engine.handbook;

import com.wanxiang.engine.scenario.ArcDef;
import com.wanxiang.engine.scenario.CharacterDef;
import com.wanxiang.engine.scenario.CombatActionDef;
import com.wanxiang.engine.scenario.Extensible;
import com.wanxiang.engine.scenario.ScenarioManifest;
import com.wanxiang.engine.scenario.TemplateDef;
import com.wanxiang.engine.scenario.WorldDef;

import java.util.List;

/** 参与引擎百科反射生成的剧本模型类注册表（所有带 @HandbookDoc 的模型类；由测试守卫双向一致）。 */
public final class HandbookModels {

    private HandbookModels() {}

    public static final List<Class<?>> CLASSES = List.of(
            Extensible.class,
            ScenarioManifest.class,
            ScenarioManifest.Entry.class,
            ScenarioManifest.PromptExtrasDef.class,
            CombatActionDef.class,
            CombatActionDef.RequirementDef.class,
            CombatActionDef.CheckDef.class,
            CombatActionDef.EffectDef.class,
            WorldDef.class,
            WorldDef.RegionDef.class,
            WorldDef.FactionDef.class,
            WorldDef.MembershipDef.class,
            WorldDef.OrgKnowledgeDef.class,
            WorldDef.FactDef.class,
            WorldDef.AnchorDef.class,
            WorldDef.AnchorEffectsDef.class,
            WorldDef.IntentDef.class,
            WorldDef.ItemEffectDef.class,
            WorldDef.ReactionDef.class,
            WorldDef.ReactionWhenDef.class,
            WorldDef.ReactionEffectsDef.class,
            WorldDef.Docs.class,
            CharacterDef.PublicFile.class,
            CharacterDef.PublicData.class,
            CharacterDef.Cover.class,
            CharacterDef.SecretFile.class,
            CharacterDef.SecretData.class,
            CharacterDef.ItemDef.class,
            CharacterDef.MotiveDef.class,
            CharacterDef.MotivesDef.class,
            CharacterDef.AgendaDef.class,
            CharacterDef.SecretDef.class,
            CharacterDef.BeliefDef.class,
            CharacterDef.RelationLine.class,
            ArcDef.class,
            ArcDef.NodeDef.class,
            ArcDef.OptionDef.class,
            ArcDef.ClueDef.class,
            ArcDef.EndingDef.class,
            ArcDef.EndingRuleDef.class,
            ArcDef.ThreatDef.class,
            TemplateDef.class,
            TemplateDef.TemplateData.class,
            TemplateDef.WorldviewDef.class
    );
}
