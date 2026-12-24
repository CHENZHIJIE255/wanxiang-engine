package com.wanxiang.engine.service.knowledge;

import com.wanxiang.engine.domain.shared.ActorKind;
import com.wanxiang.engine.domain.actor.Belief;
import com.wanxiang.engine.domain.shared.Control;
import com.wanxiang.engine.domain.content.TextBlock;
import com.wanxiang.engine.domain.content.WorldFact;
import com.wanxiang.engine.service.store.BeliefStore;
import com.wanxiang.engine.service.store.ScenarioContentStore;
import com.wanxiang.engine.service.prompt.PromptLabels;
import com.wanxiang.engine.service.read.ActorReader;
import com.wanxiang.engine.service.read.ActorView;
import com.wanxiang.engine.service.state.ActorData;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

/** 资料库：按 key 查任意资料原文 + 生成资料目录 */
@Service
@RequiredArgsConstructor
public class KnowledgeBase {

    private final ScenarioContentStore contentStore;
    private final BeliefStore beliefStore;
    private final ActorReader actorReader;

    /** 取一份资料原文：世界:world / 世界:真相 / 地区:id / 派系:id / 角色:id或名字或别名（可不带类型前缀） */
    public String docContent(String id) {
        if (id == null || id.isBlank()) return null;
        String raw = id.trim().replace('：', ':');
        String[] parts = raw.split(":");
        String type = "";
        String key;
        String sub = "";
        if (parts.length >= 3) {
            type = parts[0].trim();
            key = parts[1].trim();
            sub = parts[2].trim();
        } else if (parts.length == 2 && isActorField(parts[1].trim()) && actorReader.find(parts[0].trim()).isPresent()) {
            // 省略类型前缀的 "角色id:字段" 写法
            key = parts[0].trim();
            sub = parts[1].trim();
        } else if (parts.length == 2) {
            type = parts[0].trim();
            key = parts[1].trim();
        } else {
            key = parts[0].trim();
        }
        if (!sub.isBlank()) {
            ActorView sa = actorReader.find(key).orElse(null);
            if (sa != null) {
                String fld = switch (sub) {
                    case "persona", "性格" -> "persona";
                    case "examples", "例子", "行为例子" -> "examples";
                    case "secrets", "秘密" -> "secrets";
                    default -> sub;
                };
                String txt = contentStore.findTextBlockByOwnerIdAndField(sa.id(), fld).map(TextBlock::getContent).orElse(null);
                if (txt != null) return "# " + sa.name() + PromptLabels.get("knowledge_base.001") + fld + "\n" + txt;
            }
        }

        if (type.equals(PromptLabels.get("knowledge_base.002")) || key.equals("world") || key.equals(PromptLabels.get("knowledge_base.002")) || key.equals(PromptLabels.get("knowledge_base.003")) || key.equals("truth")) {
            if (key.equals(PromptLabels.get("knowledge_base.003")) || key.equals("truth") || key.equals(PromptLabels.get("knowledge_base.004"))) {
                StringBuilder sb = new StringBuilder(PromptLabels.get("knowledge_base.005") + protagonistName() + PromptLabels.get("knowledge_base.006"));
                for (WorldFact f : contentStore.findAllWorldFacts()) {
                    sb.append("- ").append(f.getText());
                    if (f.getLockedUntil() != null) sb.append(PromptLabels.get("knowledge_base.007")).append(f.getLockedUntil()).append(PromptLabels.get("knowledge_base.008"));
                    sb.append("\n");
                }
                return sb.toString();
            }
            String doc = contentStore.findTextBlockByOwnerIdAndField("world", "overview").map(TextBlock::getContent).orElse(null);
            if (doc != null) return doc;
        }
        // 物品：物品:<key> / item:<key> / <key>
        String itemKey = key.startsWith("i_") ? key : (key.startsWith("item:") ? "i_" + key.substring(5) : "i_" + key);
        String itemDoc = contentStore.findTextBlockByOwnerIdAndField(itemKey, "lore").map(TextBlock::getContent).orElse(null);
        if (itemDoc != null) return itemDoc;

        ActorView a = actorReader.find(key).orElse(null);
        if (a != null) {
            if (a.kind() == ActorKind.REGION) {
                String doc = contentStore.findTextBlockByOwnerIdAndField(a.id(), "lore").map(TextBlock::getContent).orElse(null);
                if (doc != null) return doc;
            }
            if (a.kind() == ActorKind.FACTION) {
                String doc = contentStore.findTextBlockByOwnerIdAndField(a.id(), "lore").map(TextBlock::getContent).orElse(null);
                if (doc != null) return doc;
                return factionText(a);
            }
            return characterCard(a);
        }
        return contentStore.findTextBlockByOwnerIdAndField(key, key.equals("world") ? "overview" : "lore")
                .map(TextBlock::getContent).orElse(null);
    }

    private boolean isActorField(String f) {
        return switch (f) {
            case "persona", "examples", "secrets", "性格", "例子", "行为例子", "秘密" -> true;
            default -> false;
        };
    }

    private String characterCard(ActorView a) {
        ActorData card = a.data();
        StringBuilder sb = new StringBuilder();
        sb.append(PromptLabels.get("knowledge_base.009")).append(a.name()).append(PromptLabels.get("knowledge_base.007")).append(a.id()).append(PromptLabels.get("knowledge_base.010"));
        String publicName = card.publicName();
        if (!publicName.isBlank() && !publicName.equals(a.name())) {
            sb.append(PromptLabels.get("knowledge_base.011")).append(publicName).append("\n");
        }
        sb.append(PromptLabels.get("knowledge_base.012")).append(a.control() == Control.PLAYER ? PromptLabels.get("knowledge_base.013") : PromptLabels.get("knowledge_base.014"));
        String role = card.role();
        if (!role.isBlank()) sb.append(PromptLabels.get("knowledge_base.015")).append(role);
        sb.append("\n");
        Map<String, Object> secInfo = card.secretInfo();
        Object trueIdentity = secInfo.get("trueIdentity");
        if (trueIdentity != null && !String.valueOf(trueIdentity).isBlank()) {
            sb.append(PromptLabels.get("knowledge_base.016")).append(trueIdentity).append("\n");
        }
        String gender = card.gender();
        if (!gender.isBlank()) sb.append(PromptLabels.get("knowledge_base.017")).append(gender).append("\n");
        String age = card.age();
        if (!age.isBlank()) sb.append(PromptLabels.get("knowledge_base.018")).append(age).append("\n");
        String appearance = card.appearance();
        if (!appearance.isBlank()) sb.append(PromptLabels.get("knowledge_base.019")).append(appearance).append("\n");
        List<String> aliases = card.aliases();
        if (!aliases.isEmpty()) sb.append(PromptLabels.get("knowledge_base.020")).append(String.join(PromptLabels.get("knowledge_base.021"), aliases)).append("\n");
        List<String> abilities = card.abilities();
        if (!abilities.isEmpty()) sb.append(PromptLabels.get("knowledge_base.022")).append(String.join(PromptLabels.get("knowledge_base.023"), abilities)).append("\n");
        List<String> items = card.itemNames();
        if (!items.isEmpty()) sb.append(PromptLabels.get("knowledge_base.024")).append(String.join(PromptLabels.get("knowledge_base.021"), items)).append("\n");
        Map<String, Object> motives = card.motives();
        if (!motives.isEmpty()) {
            if (motives.get("ultimate") instanceof Map<?, ?> u && u.get("text") != null) sb.append(PromptLabels.get("knowledge_base.025")).append(u.get("text")).append("\n");
            if (motives.get("current") instanceof Map<?, ?> c && c.get("text") != null) sb.append(PromptLabels.get("knowledge_base.026")).append(c.get("text")).append("\n");
        }
        List<String> constraints = card.constraints();
        if (!constraints.isEmpty()) sb.append(PromptLabels.get("knowledge_base.027")).append(String.join(PromptLabels.get("knowledge_base.023"), constraints)).append("\n");
        Map<String, Object> cover = card.cover();
        if (!cover.isEmpty()) {
            sb.append(PromptLabels.get("knowledge_base.028")).append(cover.get("name") == null ? "" : cover.get("name"));
            if (cover.get("job") != null) sb.append(PromptLabels.get("knowledge_base.029")).append(cover.get("job"));
            if (cover.get("language") != null) sb.append(PromptLabels.get("knowledge_base.029")).append(cover.get("language"));
            sb.append("\n");
        }
        contentStore.findTextBlockByOwnerIdAndField(a.id(), "persona").ifPresent(tb -> sb.append(PromptLabels.get("knowledge_base.030")).append(tb.getContent()).append("\n"));
        contentStore.findTextBlockByOwnerIdAndField(a.id(), "examples").ifPresent(tb -> sb.append(PromptLabels.get("knowledge_base.031")).append(tb.getContent()).append("\n"));
        contentStore.findTextBlockByOwnerIdAndField(a.id(), "secrets").ifPresent(tb -> sb.append(PromptLabels.get("knowledge_base.032")).append(protagonistName()).append(PromptLabels.get("knowledge_base.006")).append(tb.getContent()).append("\n"));
        List<Belief> bs = beliefStore.findByHolderId(a.id());
        if (!bs.isEmpty()) {
            sb.append(PromptLabels.get("knowledge_base.033"));
            for (Belief b : bs) sb.append("- ").append(b.getText()).append("\n");
        }
        String out = sb.toString();
        return out.length() > 1400 ? out.substring(0, 1400) + PromptLabels.get("knowledge_base.034") : out;
    }

    private String factionText(ActorView a) {
        StringBuilder sb = new StringBuilder(PromptLabels.get("knowledge_base.035")).append(a.name()).append("\n");
        for (String line : a.data().commonKnowledge()) sb.append("- ").append(line).append("\n");
        return sb.toString();
    }

    /** 资料目录：所有可查 key 一行一个，只给类型/名称/身份摘要 */
    public String docCatalog() {
        return docCatalog(protagonistName());
    }

    public String docCatalog(String protagonistName) {
        String protagonist = protagonistName == null || protagonistName.isBlank() ? protagonistName() : protagonistName.trim();
        StringBuilder sb = new StringBuilder(PromptLabels.get("knowledge_base.036"));
        String worldLabel = contentStore.findTextBlockByOwnerIdAndField("world", "overview")
                .map(tb -> tb.getContent().replaceAll("\\r", "").split("\\n")[0].replaceFirst("^#+\\s*", "").trim())
                .orElse("");
        if (worldLabel.length() > 60) worldLabel = worldLabel.substring(0, 60) + PromptLabels.get("knowledge_base.034");
        sb.append(PromptLabels.get("knowledge_base.037")).append(worldLabel.isBlank() ? "" : PromptLabels.get("knowledge_base.038") + worldLabel).append("\n");
        sb.append(PromptLabels.get("knowledge_base.039")).append(protagonist).append(PromptLabels.get("knowledge_base.040"));
        for (ActorView a : actorReader.regions()) {
            sb.append(PromptLabels.get("knowledge_base.041")).append(a.id()).append(PromptLabels.get("knowledge_base.038")).append(a.name()).append("\n");
        }
        for (ActorView a : actorReader.factions()) {
            sb.append(PromptLabels.get("knowledge_base.042")).append(a.id()).append(PromptLabels.get("knowledge_base.038")).append(a.name()).append("\n");
        }
        for (TextBlock tb : contentStore.findAllTextBlocks()) {
            if ("lore".equals(tb.getField()) && tb.getOwnerId() != null && tb.getOwnerId().startsWith("i_")) {
                String first = tb.getContent().replaceAll("\\r", "").split("\\n")[0].replaceFirst("^#+\\s*", "").trim();
                if (first.length() > 40) first = first.substring(0, 40) + PromptLabels.get("knowledge_base.034");
                sb.append(PromptLabels.get("knowledge_base.043")).append(tb.getOwnerId().substring(2)).append(PromptLabels.get("knowledge_base.038")).append(first).append("\n");
            }
        }
        for (ActorView a : actorReader.allIndividuals()) {
            String role = a.data().role();
            if (role.length() > 28) role = role.substring(0, 28) + PromptLabels.get("knowledge_base.034");
            boolean known = a.data().known();
            // 未识破角色只展示公开称呼与公开身份，不把真名/隐藏身份直接给到资料目录
            String shownName = a.name();
            if (!known) {
                Object pn = a.data().publicInfo().get("publicName");
                if (pn == null) {
                    String topPublicName = a.data().publicName();
                    if (!topPublicName.isBlank()) pn = topPublicName;
                }
                if (pn != null && !String.valueOf(pn).isBlank()) shownName = String.valueOf(pn);
            }
            sb.append(PromptLabels.get("knowledge_base.044")).append(a.id()).append(PromptLabels.get("knowledge_base.038")).append(shownName);
            if (known) sb.append(PromptLabels.get("knowledge_base.045")).append(protagonist).append(PromptLabels.get("knowledge_base.046")); else sb.append(PromptLabels.get("knowledge_base.047"));
            if (!role.isBlank()) sb.append(PromptLabels.get("knowledge_base.007")).append(role).append(PromptLabels.get("knowledge_base.048"));
            sb.append("\n");
        }
        return sb.toString();
    }

    /** 当前主角角色名（由 Control.PLAYER 的角色卡决定；自定义主角后自动跟随 Actor.name） */
    private String protagonistName() {
        for (ActorView a : actorReader.allIndividuals()) {
            if (a.control() == Control.PLAYER && a.name() != null && !a.name().isBlank()) return a.name();
        }
        return PromptLabels.get("knowledge_base.049");
    }
}
