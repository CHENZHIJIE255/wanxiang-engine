package com.lingdi.service.knowledge;

import com.lingdi.entity.Actor;
import com.lingdi.entity.ActorKind;
import com.lingdi.entity.Belief;
import com.lingdi.entity.Control;
import com.lingdi.entity.TextBlock;
import com.lingdi.entity.WorldFact;
import com.lingdi.repo.ActorRepo;
import com.lingdi.repo.BeliefRepo;
import com.lingdi.repo.TextBlockRepo;
import com.lingdi.repo.WorldFactRepo;
import com.lingdi.service.ActorDirectory;
import com.lingdi.service.prompt.PromptLabels;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

/** 资料库：按 key 查任意资料原文 + 生成资料目录 */
@Service
@RequiredArgsConstructor
public class KnowledgeBase {

    private final WorldFactRepo worldFactRepo;
    private final TextBlockRepo textBlockRepo;
    private final BeliefRepo beliefRepo;
    private final ActorRepo actorRepo;
    private final ActorDirectory actorDirectory;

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
        } else if (parts.length == 2 && isActorField(parts[1].trim()) && actorDirectory.find(parts[0].trim()) != null) {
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
            Actor sa = actorDirectory.find(key);
            if (sa != null) {
                String fld = switch (sub) {
                    case "persona", "性格" -> "persona";
                    case "examples", "例子", "行为例子" -> "examples";
                    case "secrets", "秘密" -> "secrets";
                    default -> sub;
                };
                String txt = textBlockRepo.findByOwnerIdAndField(sa.getId(), fld).map(TextBlock::getContent).orElse(null);
                if (txt != null) return "# " + sa.getName() + PromptLabels.get("knowledge_base.001") + fld + "\n" + txt;
            }
        }

        if (type.equals(PromptLabels.get("knowledge_base.002")) || key.equals("world") || key.equals(PromptLabels.get("knowledge_base.002")) || key.equals(PromptLabels.get("knowledge_base.003")) || key.equals("truth")) {
            if (key.equals(PromptLabels.get("knowledge_base.003")) || key.equals("truth") || key.equals(PromptLabels.get("knowledge_base.004"))) {
                StringBuilder sb = new StringBuilder(PromptLabels.get("knowledge_base.005") + protagonistName() + PromptLabels.get("knowledge_base.006"));
                for (WorldFact f : worldFactRepo.findAll()) {
                    sb.append("- ").append(f.getText());
                    if (f.getLockedUntil() != null) sb.append(PromptLabels.get("knowledge_base.007")).append(f.getLockedUntil()).append(PromptLabels.get("knowledge_base.008"));
                    sb.append("\n");
                }
                return sb.toString();
            }
            String doc = textBlockRepo.findByOwnerIdAndField("world", "overview").map(TextBlock::getContent).orElse(null);
            if (doc != null) return doc;
        }
        // 物品：物品:<key> / item:<key> / <key>
        String itemKey = key.startsWith("i_") ? key : (key.startsWith("item:") ? "i_" + key.substring(5) : "i_" + key);
        String itemDoc = textBlockRepo.findByOwnerIdAndField(itemKey, "lore").map(TextBlock::getContent).orElse(null);
        if (itemDoc != null) return itemDoc;

        Actor a = actorDirectory.find(key);
        if (a != null) {
            if (a.getKind() == ActorKind.REGION) {
                String doc = textBlockRepo.findByOwnerIdAndField(a.getId(), "lore").map(TextBlock::getContent).orElse(null);
                if (doc != null) return doc;
            }
            if (a.getKind() == ActorKind.FACTION) {
                String doc = textBlockRepo.findByOwnerIdAndField(a.getId(), "lore").map(TextBlock::getContent).orElse(null);
                if (doc != null) return doc;
                return factionText(a);
            }
            return characterCard(a);
        }
        return textBlockRepo.findByOwnerIdAndField(key, key.equals("world") ? "overview" : "lore")
                .map(TextBlock::getContent).orElse(null);
    }

    private boolean isActorField(String f) {
        return switch (f) {
            case "persona", "examples", "secrets", "性格", "例子", "行为例子", "秘密" -> true;
            default -> false;
        };
    }

    private String characterCard(Actor a) {
        StringBuilder sb = new StringBuilder();
        Map<String, Object> d = a.getData();
        sb.append(PromptLabels.get("knowledge_base.009")).append(a.getName()).append(PromptLabels.get("knowledge_base.007")).append(a.getId()).append(PromptLabels.get("knowledge_base.010"));
        if (d.get("publicName") != null && !String.valueOf(d.get("publicName")).isBlank()
                && !String.valueOf(d.get("publicName")).equals(a.getName())) {
            sb.append(PromptLabels.get("knowledge_base.011")).append(d.get("publicName")).append("\n");
        }
        sb.append(PromptLabels.get("knowledge_base.012")).append(a.getControl() == Control.PLAYER ? PromptLabels.get("knowledge_base.013") : PromptLabels.get("knowledge_base.014"));
        if (d.get("role") != null) sb.append(PromptLabels.get("knowledge_base.015")).append(d.get("role"));
        sb.append("\n");
        if (d.get("secretInfo") instanceof Map<?, ?> si && si.get("trueIdentity") != null
                && !String.valueOf(si.get("trueIdentity")).isBlank()) {
            sb.append(PromptLabels.get("knowledge_base.016")).append(si.get("trueIdentity")).append("\n");
        }
        if (d.get("gender") != null) sb.append(PromptLabels.get("knowledge_base.017")).append(d.get("gender")).append("\n");
        if (d.get("age") != null) sb.append(PromptLabels.get("knowledge_base.018")).append(d.get("age")).append("\n");
        if (d.get("appearance") != null) sb.append(PromptLabels.get("knowledge_base.019")).append(d.get("appearance")).append("\n");
        Object al = d.get("aliases");
        if (al instanceof List<?> ll && !ll.isEmpty()) sb.append(PromptLabels.get("knowledge_base.020")).append(String.join(PromptLabels.get("knowledge_base.021"), ll.stream().map(String::valueOf).toList())).append("\n");
        Object ab = d.get("abilities");
        if (ab instanceof List<?> abl && !abl.isEmpty()) sb.append(PromptLabels.get("knowledge_base.022")).append(String.join(PromptLabels.get("knowledge_base.023"), abl.stream().map(String::valueOf).toList())).append("\n");
        Object it = d.get("items");
        if (it instanceof List<?> itl && !itl.isEmpty()) {
            List<String> names = new java.util.ArrayList<>();
            for (Object o : itl) {
                if (o instanceof Map<?, ?> im && im.get("name") != null) names.add(String.valueOf(im.get("name")));
                else if (o != null) names.add(String.valueOf(o));
            }
            if (!names.isEmpty()) sb.append(PromptLabels.get("knowledge_base.024")).append(String.join(PromptLabels.get("knowledge_base.021"), names)).append("\n");
        }
        Object mv = d.get("motives");
        if (mv instanceof Map<?, ?> mm) {
            if (mm.get("ultimate") instanceof Map<?, ?> u && u.get("text") != null) sb.append(PromptLabels.get("knowledge_base.025")).append(u.get("text")).append("\n");
            if (mm.get("current") instanceof Map<?, ?> c && c.get("text") != null) sb.append(PromptLabels.get("knowledge_base.026")).append(c.get("text")).append("\n");
        }
        Object cs = d.get("constraints");
        if (cs instanceof List<?> cl && !cl.isEmpty()) sb.append(PromptLabels.get("knowledge_base.027")).append(String.join(PromptLabels.get("knowledge_base.023"), cl.stream().map(String::valueOf).toList())).append("\n");
        Object cov = d.get("cover");
        if (cov instanceof Map<?, ?> cm && !cm.isEmpty()) {
            sb.append(PromptLabels.get("knowledge_base.028")).append(cm.get("name") == null ? "" : cm.get("name"));
            if (cm.get("job") != null) sb.append(PromptLabels.get("knowledge_base.029")).append(cm.get("job"));
            if (cm.get("language") != null) sb.append(PromptLabels.get("knowledge_base.029")).append(cm.get("language"));
            sb.append("\n");
        }
        textBlockRepo.findByOwnerIdAndField(a.getId(), "persona").ifPresent(tb -> sb.append(PromptLabels.get("knowledge_base.030")).append(tb.getContent()).append("\n"));
        textBlockRepo.findByOwnerIdAndField(a.getId(), "examples").ifPresent(tb -> sb.append(PromptLabels.get("knowledge_base.031")).append(tb.getContent()).append("\n"));
        textBlockRepo.findByOwnerIdAndField(a.getId(), "secrets").ifPresent(tb -> sb.append(PromptLabels.get("knowledge_base.032")).append(protagonistName()).append(PromptLabels.get("knowledge_base.006")).append(tb.getContent()).append("\n"));
        List<Belief> bs = beliefRepo.findByHolderId(a.getId());
        if (!bs.isEmpty()) {
            sb.append(PromptLabels.get("knowledge_base.033"));
            for (Belief b : bs) sb.append("- ").append(b.getText()).append("\n");
        }
        String out = sb.toString();
        return out.length() > 1400 ? out.substring(0, 1400) + PromptLabels.get("knowledge_base.034") : out;
    }

    private String factionText(Actor a) {
        StringBuilder sb = new StringBuilder(PromptLabels.get("knowledge_base.035")).append(a.getName()).append("\n");
        Object ck = a.getData().get("commonKnowledge");
        if (ck instanceof List<?> cl) for (Object o : cl) sb.append("- ").append(o).append("\n");
        return sb.toString();
    }

    /** 资料目录：所有可查 key 一行一个，只给类型/名称/身份摘要 */
    public String docCatalog() {
        return docCatalog(protagonistName());
    }

    public String docCatalog(String protagonistName) {
        String protagonist = protagonistName == null || protagonistName.isBlank() ? protagonistName() : protagonistName.trim();
        StringBuilder sb = new StringBuilder(PromptLabels.get("knowledge_base.036"));
        String worldLabel = textBlockRepo.findByOwnerIdAndField("world", "overview")
                .map(tb -> tb.getContent().replaceAll("\\r", "").split("\\n")[0].replaceFirst("^#+\\s*", "").trim())
                .orElse("");
        if (worldLabel.length() > 60) worldLabel = worldLabel.substring(0, 60) + PromptLabels.get("knowledge_base.034");
        sb.append(PromptLabels.get("knowledge_base.037")).append(worldLabel.isBlank() ? "" : PromptLabels.get("knowledge_base.038") + worldLabel).append("\n");
        sb.append(PromptLabels.get("knowledge_base.039")).append(protagonist).append(PromptLabels.get("knowledge_base.040"));
        List<Actor> actors = actorRepo.findAll();
        for (Actor a : actors) {
            if (a.getKind() == ActorKind.REGION) sb.append(PromptLabels.get("knowledge_base.041")).append(a.getId()).append(PromptLabels.get("knowledge_base.038")).append(a.getName()).append("\n");
        }
        for (Actor a : actors) {
            if (a.getKind() != ActorKind.FACTION) continue;
            sb.append(PromptLabels.get("knowledge_base.042")).append(a.getId()).append(PromptLabels.get("knowledge_base.038")).append(a.getName()).append("\n");
        }
        for (TextBlock tb : textBlockRepo.findAll()) {
            if ("lore".equals(tb.getField()) && tb.getOwnerId() != null && tb.getOwnerId().startsWith("i_")) {
                String first = tb.getContent().replaceAll("\\r", "").split("\\n")[0].replaceFirst("^#+\\s*", "").trim();
                if (first.length() > 40) first = first.substring(0, 40) + PromptLabels.get("knowledge_base.034");
                sb.append(PromptLabels.get("knowledge_base.043")).append(tb.getOwnerId().substring(2)).append(PromptLabels.get("knowledge_base.038")).append(first).append("\n");
            }
        }
        for (Actor a : actors) {
            if (a.getKind() != ActorKind.INDIVIDUAL) continue;
            Object ro = a.getData().get("role");
            String role = ro == null ? "" : String.valueOf(ro);
            if (role.length() > 28) role = role.substring(0, 28) + PromptLabels.get("knowledge_base.034");
            boolean known = Boolean.TRUE.equals(a.getData().get("known")) || "true".equalsIgnoreCase(String.valueOf(a.getData().get("known")));
            // 未识破角色只展示公开称呼与公开身份，不把真名/隐藏身份直接给到资料目录
            String shownName = a.getName();
            if (!known) {
                Object pn = null;
                if (a.getData().get("publicInfo") instanceof Map<?, ?> pi) pn = pi.get("publicName");
                if (pn == null && a.getData().get("publicName") != null) pn = a.getData().get("publicName");
                if (pn != null && !String.valueOf(pn).isBlank()) shownName = String.valueOf(pn);
            }
            sb.append(PromptLabels.get("knowledge_base.044")).append(a.getId()).append(PromptLabels.get("knowledge_base.038")).append(shownName);
            if (known) sb.append(PromptLabels.get("knowledge_base.045")).append(protagonist).append(PromptLabels.get("knowledge_base.046")); else sb.append(PromptLabels.get("knowledge_base.047"));
            if (!role.isBlank()) sb.append(PromptLabels.get("knowledge_base.007")).append(role).append(PromptLabels.get("knowledge_base.048"));
            sb.append("\n");
        }
        return sb.toString();
    }

    /** 当前主角角色名（由 Control.PLAYER 的角色卡决定；自定义主角后自动跟随 Actor.name） */
    private String protagonistName() {
        for (Actor a : actorRepo.findAll()) {
            if (a.getControl() == Control.PLAYER && a.getName() != null && !a.getName().isBlank()) return a.getName();
        }
        return PromptLabels.get("knowledge_base.049");
    }
}
