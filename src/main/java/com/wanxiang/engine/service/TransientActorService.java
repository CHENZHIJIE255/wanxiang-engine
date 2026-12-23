package com.wanxiang.engine.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.wanxiang.engine.entity.Actor;
import com.wanxiang.engine.entity.ActorKind;
import com.wanxiang.engine.entity.Control;
import com.wanxiang.engine.entity.SaveState;
import com.wanxiang.engine.entity.Template;
import com.wanxiang.engine.repo.ActorRepo;
import com.wanxiang.engine.repo.TemplateRepo;
import com.wanxiang.engine.service.read.ActorReader;
import com.wanxiang.engine.service.read.ActorView;
import com.wanxiang.engine.service.state.ActorData;
import com.wanxiang.engine.service.state.SaveStateData;
import com.wanxiang.engine.service.state.TransientActorData;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** 临时角色卡（路人模板派生）的登记、出现刷新与过期清理 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TransientActorService {

    private final ActorRepo actorRepo;
    private final TemplateRepo templateRepo;
    private final IdGen idGen;
    private final ActorReader actorReader;

    public void registerNewActors(JsonNode arr, SaveState st) {
        if (arr == null || !arr.isArray()) return;
        int turn = SaveStateData.of(st).turnNo() + 1;
        List<Template> candidates = transientTemplates();
        for (JsonNode n : arr) {
            String name = n.path("name").asText("").trim();
            if (name.isBlank()) continue;
            ActorView existingView = actorReader.find(name).orElse(null);
            if (existingView != null) {
                Actor existing = actorRepo.findById(existingView.id()).orElse(null);
                if (existing != null) mergeAliasIfNeeded(existing, name);
                continue;
            }
            if (isPlayerCover(st, name)) {
                log.warn("忽略把主角伪装身份登记为新角色：{}", name);
                continue;
            }
            String role = n.path("role").asText("路人");
            String requested = n.path("template").asText("");
            if (requested.isBlank()) requested = n.path("templateId").asText("");
            Template chosen = resolveTransientTemplate(candidates, requested, name, role);
            // 从带 transientBase 标记的基类模板派生临时角色卡，用完即毁
            List<String> templates = new ArrayList<>();
            if (chosen != null) templates.add(chosen.getId());
            Actor actor = Actor.builder().id(idGen.next("c")).name(name)
                    .kind(ActorKind.INDIVIDUAL).control(Control.AI)
                    .templates(templates)
                    .data(new LinkedHashMap<>()).build();
            TransientActorData.of(actor).initialize(role, turn, chosen == null ? null : chosen.getId());
            actorRepo.save(actor);
        }
    }

    /** 已存在角色被简称/别名再次登记时，只补别名，不重复建卡 */
    private void mergeAliasIfNeeded(Actor existing, String alias) {
        if (existing == null || alias == null || alias.isBlank() || alias.equals(existing.getName())) return;
        if (!ActorData.of(existing).addAlias(alias)) return;
        actorRepo.save(existing);
        log.info("合并角色简称/别名：{} -> {}（{}）", alias, existing.getName(), existing.getId());
    }

    /** 主角本人/别名/伪装身份不算新角色（避免模型把记者化名登记成临时 NPC） */
    private boolean isPlayerCover(SaveState st, String name) {
        if (st.getPlayerId() == null) return false;
        ActorView player = actorReader.find(st.getPlayerId()).orElse(null);
        if (player == null) return false;
        if (name.equals(player.name())) return true;
        for (String alias : player.aliases()) {
            if (name.equals(alias)) return true;
        }
        Map<String, Object> cover = player.cover();
        if (cover.get("name") != null) {
            String coverName = String.valueOf(cover.get("name"));
            String base = coverName.replaceAll("[（(].*$", "").trim();
            if (name.equals(coverName) || name.equals(base)) return true;
        }
        return false;
    }

    /** 临时角色名字若其实是某个正式角色的名字/别名（历史脏数据），立即清理 */
    private boolean duplicatesRegisteredAlias(Actor transientActor) {
        String name = transientActor.getName();
        for (Actor a : actorRepo.findAll()) {
            if (a.getId().equals(transientActor.getId()) || isTransient(a)) continue;
            if (name.equals(a.getName())) return true;
            for (String alias : ActorData.of(a).aliases()) {
                if (name.equals(alias)) return true;
            }
        }
        return false;
    }

    /** 所有可用作临时角色的基类模板（由剧本模板数据里的 transientBase=true 标记，不写死 id），按 id 排序保证确定性 */
    public List<Template> transientTemplates() {
        List<Template> list = new ArrayList<>();
        for (Template t : templateRepo.findAll()) {
            if (isTransientBase(t)) list.add(t);
        }
        list.sort(Comparator.comparing(t -> t.getId() == null ? "" : t.getId()));
        return list;
    }

    /** 给 GM/审校/记录员以及编辑器用的路人模板目录（只含选择所需信息，不泄露整段设定） */
    public List<Map<String, Object>> transientTemplateCatalog() {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Template t : transientTemplates()) {
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("id", t.getId());
            entry.put("name", t.getName() == null || t.getName().isBlank() ? t.getId() : t.getName());
            entry.put("tags", templateTags(t));
            entry.put("default", isDefaultTemplate(t));
            Map<String, Object> data = t.getData() == null ? Map.of() : t.getData();
            Object desc = data.get("description") != null ? data.get("description") : data.get("summary");
            if (desc != null && !String.valueOf(desc).isBlank()) entry.put("description", String.valueOf(desc).trim());
            out.add(entry);
        }
        return out;
    }

    /**
     * 选择临时角色模板：
     * 1) new_actors[*].template 明确指定且是可用路人模板；
     * 2) 用 name + role 文本匹配模板 tags（命中标签数最多者，同分按 id 排序）；
     * 3) data.default=true 的默认模板；
     * 4) 按 id 排序的第一个路人模板。
     */
    Template resolveTransientTemplate(List<Template> candidates, String requested, String name, String role) {
        if (candidates == null || candidates.isEmpty()) return null;
        String wanted = requested == null ? "" : requested.trim();
        if (!wanted.isBlank()) {
            for (Template t : candidates) {
                if (wanted.equals(t.getId())) return t;
            }
            log.warn("new_actors 指定的路人模板不存在或不是路人模板：{}（{}），将自动选择", wanted, name);
        }
        String haystack = ((name == null ? "" : name) + " " + (role == null ? "" : role)).toLowerCase(Locale.ROOT);
        Template best = null;
        int bestScore = 0;
        for (Template t : candidates) {
            int score = 0;
            for (String tag : templateTags(t)) {
                String needle = tag.toLowerCase(Locale.ROOT);
                if (!needle.isBlank() && haystack.contains(needle)) score++;
            }
            if (score > bestScore) {
                best = t;
                bestScore = score;
            }
        }
        if (best != null) return best;
        for (Template t : candidates) {
            if (isDefaultTemplate(t)) return t;
        }
        return candidates.get(0);
    }

    public static boolean isTransientBase(Template t) {
        if (t == null || t.getData() == null) return false;
        Object v = t.getData().get("transientBase");
        return Boolean.TRUE.equals(v) || "true".equalsIgnoreCase(String.valueOf(v));
    }

    public static boolean isDefaultTemplate(Template t) {
        if (t == null || t.getData() == null) return false;
        Object v = t.getData().get("default");
        return Boolean.TRUE.equals(v) || "true".equalsIgnoreCase(String.valueOf(v));
    }

    /** 模板标签支持 tags 数组或逗号分隔字符串（兼容 matchKeywords 字段名） */
    public static List<String> templateTags(Template t) {
        if (t == null || t.getData() == null) return List.of();
        Object raw = t.getData().get("tags");
        if (raw == null) raw = t.getData().get("matchKeywords");
        Set<String> out = new LinkedHashSet<>();
        if (raw instanceof List<?> list) {
            for (Object o : list) {
                if (o != null && !String.valueOf(o).isBlank()) out.add(String.valueOf(o).trim());
            }
        } else if (raw != null) {
            for (String s : String.valueOf(raw).split("[,，、;；]+")) {
                if (!s.isBlank()) out.add(s.trim());
            }
        }
        return new ArrayList<>(out);
    }

    public boolean isTransient(Actor a) {
        return a != null && ActorData.of(a).transientActor();
    }

    /** 本回合叙事里提到了的临时角色 → 刷新 lastSeenTurn */
    public void touchTransientActors(SaveState st, String narration) {
        if (narration == null || narration.isBlank()) return;
        int turn = SaveStateData.of(st).turnNo() + 1;
        for (Actor a : actorRepo.findAll()) {
            if (a.getKind() != ActorKind.INDIVIDUAL || a.getControl() != Control.AI || !isTransient(a)) continue;
            TransientActorData transientData = TransientActorData.of(a);
            List<String> names = new ArrayList<>();
            names.add(a.getName());
            names.addAll(transientData.aliases());
            if (names.stream().anyMatch(narration::contains)) {
                transientData.touchSeen(turn);
                actorRepo.save(a);
            }
        }
    }

    /** 连续 3 回合没再出现的临时角色 → 删除（从存档与 npcStatus/partyStatus 里一并清掉）；随行中的不删 */
    public void expireTransientActors(SaveState st) {
        SaveStateData data = SaveStateData.of(st);
        int turn = data.turnNo() + 1;
        Map<String, Object> status = data.npcStatus();
        Map<String, Object> psm = data.partyStatus();
        boolean changed = false;
        for (Actor a : actorRepo.findAll()) {
            if (a.getKind() != ActorKind.INDIVIDUAL || a.getControl() != Control.AI || !isTransient(a)) continue;
            if (isPlayerCover(st, a.getName()) || duplicatesRegisteredAlias(a)) {
                status.remove(a.getName());
                psm.remove(a.getName());
                actorRepo.delete(a);
                changed = true;
                continue;
            }
            // 临时随行角色：只要还标着【随行 with】就不删
            Object pe = psm.get(a.getName());
            if (pe instanceof Map<?, ?> em && "with".equals(String.valueOf(em.get("mode")))) continue;
            int last = TransientActorData.of(a).lastSeenTurn();
            if (turn - last >= 3) {
                status.remove(a.getName());
                psm.remove(a.getName());
                actorRepo.delete(a);
                changed = true;
            }
        }
        if (changed) {
            data.npcStatus(status);
            data.partyStatus(psm);
        }
    }
}
