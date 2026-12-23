package com.wanxiang.engine.service.knowledge;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanxiang.engine.entity.Actor;
import com.wanxiang.engine.entity.ActorKind;
import com.wanxiang.engine.entity.Belief;
import com.wanxiang.engine.entity.Control;
import com.wanxiang.engine.entity.Event;
import com.wanxiang.engine.entity.EventActor;
import com.wanxiang.engine.entity.Membership;
import com.wanxiang.engine.entity.OrgKnowledge;
import com.wanxiang.engine.entity.SaveState;
import com.wanxiang.engine.entity.WorldFact;
import com.wanxiang.engine.repo.ActorRepo;
import com.wanxiang.engine.repo.BeliefRepo;
import com.wanxiang.engine.repo.EventActorRepo;
import com.wanxiang.engine.repo.EventRepo;
import com.wanxiang.engine.repo.MembershipRepo;
import com.wanxiang.engine.repo.OrgKnowledgeRepo;
import com.wanxiang.engine.repo.WorldFactRepo;
import com.wanxiang.engine.service.ActorDisplayNameResolver;
import com.wanxiang.engine.service.ActorImpressionResolver;
import com.wanxiang.engine.service.character.CharacterDataSupport;
import com.wanxiang.engine.service.read.ActorReader;
import com.wanxiang.engine.service.read.ActorView;
import com.wanxiang.engine.service.state.ActorData;
import com.wanxiang.engine.service.state.SaveStateData;
import com.wanxiang.engine.service.secret.SecretAuthorizationPolicy;
import com.wanxiang.engine.service.secret.SecretKnowledgeService;
import com.wanxiang.engine.service.secret.SecretStateStore;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 角色知识/认知边界：public/secret 分级、relations/impressions 视图、
 * 客观秘密授权（secret.knownBy + 运行时目击学习）、个人信念/组织知识/亲历事件。
 * 注意区分：
 * - 客观授权（knowsSecret）：决定一个角色是否被允许说出某条秘密；
 * - 主观认知（impressions/relations）：角色“以为/感觉”对方是谁、态度如何。
 */
@Service
@RequiredArgsConstructor
public class KnowledgeService {

    private final BeliefRepo beliefRepo;
    private final MembershipRepo membershipRepo;
    private final OrgKnowledgeRepo orgKnowledgeRepo;
    private final EventActorRepo eventActorRepo;
    private final WorldFactRepo worldFactRepo;
    private final EventRepo eventRepo;
    private final ActorRepo actorRepo;
    private final ActorReader actorReader;
    private final ObjectMapper om;
    private final SecretStateStore secretStateStore;
    private final SecretAuthorizationPolicy secretAuthorizationPolicy;
    private final ActorDisplayNameResolver actorDisplayNameResolver;
    private final ActorImpressionResolver actorImpressionResolver;

    /** 这个角色现在“能引用”的信念文本 */
    public List<Belief> visibleBeliefs(String holderId) {
        return beliefRepo.findByHolderId(holderId);
    }

    /** 这个角色所属组织里，按密级可见的组织知识 */
    public Set<OrgKnowledge> visibleOrgKnowledge(String actorId) {
        Set<OrgKnowledge> out = new HashSet<>();
        for (Membership m : membershipRepo.findByActorId(actorId)) {
            out.addAll(orgKnowledgeRepo.findByOrgIdAndMinClearanceLessThanEqual(
                    m.getOrgId(), m.getClearance()));
        }
        return out;
    }

    /** 这个角色参与或目击过的事件 id */
    public Set<String> visibleEventIds(String actorId) {
        Set<String> out = new HashSet<>();
        for (EventActor ea : eventActorRepo.findByActorId(actorId)) {
            out.add(ea.getEventId());
        }
        return out;
    }

    /** 这个角色亲历的最近事件（按时间升序） */
    public List<Event> visibleEvents(String actorId, int limit) {
        List<Event> events = new ArrayList<>();
        for (String id : visibleEventIds(actorId)) eventRepo.findById(id).ifPresent(events::add);
        events.sort(Comparator.comparingInt(Event::getDay).thenComparingInt(Event::getHour).thenComparingInt(Event::getMinute));
        if (limit > 0 && events.size() > limit) return new ArrayList<>(events.subList(events.size() - limit, events.size()));
        return events;
    }

    /** 所属组织里可见的知识文本 */
    public List<String> orgKnowledgeTexts(String actorId) {
        List<String> out = new ArrayList<>();
        for (OrgKnowledge k : visibleOrgKnowledge(actorId)) {
            String txt = k.getFactId() == null ? null
                    : worldFactRepo.findById(k.getFactId()).map(WorldFact::getText).orElse(null);
            if (txt != null && !txt.isBlank()) out.add(txt);
        }
        return out;
    }

    // ================= 结构化角色文件视图 =================

    @SuppressWarnings("unchecked")
    public Map<String, Object> publicInfo(Actor a) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (a == null) return out;
        Map<String, Object> d = a.getData() == null ? Map.of() : a.getData();
        if (d.get("publicInfo") instanceof Map<?, ?> m) {
            for (Map.Entry<?, ?> e : m.entrySet()) out.put(String.valueOf(e.getKey()), e.getValue());
        } else {
            for (String key : List.of("role", "aliases", "known", "gender", "age", "appearance", "cover")) {
                if (d.get(key) != null) out.put(key, d.get(key));
            }
        }
        Object pn = out.get("publicName");
        if (pn == null || String.valueOf(pn).isBlank()) out.put("publicName", a.getName());
        return out;
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> secretInfo(Actor a) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (a == null) return out;
        Map<String, Object> d = a.getData() == null ? Map.of() : a.getData();
        if (d.get("secretInfo") instanceof Map<?, ?> m) {
            for (Map.Entry<?, ?> e : m.entrySet()) out.put(String.valueOf(e.getKey()), e.getValue());
        } else {
            Object role = d.get("role");
            out.put("trueIdentity", role == null ? "" : String.valueOf(role));
        }
        Object tn = out.get("trueName");
        if (tn == null || String.valueOf(tn).isBlank()) out.put("trueName", a.getName());
        if (!out.containsKey("trueIdentity")) out.put("trueIdentity", "");
        return out;
    }

    public Map<String, Object> publicInfoView(ActorView a) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (a == null) return out;
        ActorData data = a.data();
        if (data.hasPublicInfo()) {
            out.putAll(data.publicInfo());
        } else {
            String role = data.role();
            if (!role.isBlank()) out.put("role", role);
            List<String> aliases = data.aliases();
            if (!aliases.isEmpty()) out.put("aliases", aliases);
            if (data.known()) out.put("known", true);
            String gender = data.gender();
            if (!gender.isBlank()) out.put("gender", gender);
            String age = data.age();
            if (!age.isBlank()) out.put("age", age);
            String appearance = data.appearance();
            if (!appearance.isBlank()) out.put("appearance", appearance);
            Map<String, Object> cover = data.cover();
            if (!cover.isEmpty()) out.put("cover", cover);
        }
        Object pn = out.get("publicName");
        if (pn == null || String.valueOf(pn).isBlank()) out.put("publicName", a.name());
        return out;
    }

    /** 某个角色自己的秘密列表（secret.json.data.secrets） */
    public Map<String, Object> secretInfoView(ActorView a) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (a == null) return out;
        ActorData data = a.data();
        if (data.hasSecretInfo()) {
            out.putAll(data.secretInfo());
        } else {
            out.put("trueIdentity", data.role());
        }
        Object tn = out.get("trueName");
        if (tn == null || String.valueOf(tn).isBlank()) out.put("trueName", a.name());
        if (!out.containsKey("trueIdentity")) out.put("trueIdentity", "");
        return out;
    }

    public List<Map<String, Object>> secretsOf(Actor a) {
        if (a == null) return List.of();
        Object raw = secretInfo(a).get("secrets");
        List<Map<String, Object>> out = new ArrayList<>();
        if (raw instanceof List<?> list) {
            for (Object o : list) {
                if (o instanceof Map<?, ?> m) {
                    Map<String, Object> copy = new LinkedHashMap<>();
                    for (Map.Entry<?, ?> e : m.entrySet()) copy.put(String.valueOf(e.getKey()), e.getValue());
                    if (!copy.containsKey("id") || String.valueOf(copy.get("id")).isBlank()) {
                        copy.put("id", a.getId() + "_sec_" + (out.size() + 1));
                    }
                    copy.putIfAbsent("ownerId", a.getId());
                    out.add(copy);
                }
            }
        }
        return out;
    }

    public List<Map<String, Object>> secretsOfView(ActorView a) {
        if (a == null) return List.of();
        Object raw = secretInfoView(a).get("secrets");
        List<Map<String, Object>> out = new ArrayList<>();
        if (raw instanceof List<?> list) {
            for (Object o : list) {
                if (o instanceof Map<?, ?> m) {
                    Map<String, Object> copy = new LinkedHashMap<>();
                    for (Map.Entry<?, ?> e : m.entrySet()) copy.put(String.valueOf(e.getKey()), e.getValue());
                    if (!copy.containsKey("id") || String.valueOf(copy.get("id")).isBlank()) {
                        copy.put("id", a.id() + "_sec_" + (out.size() + 1));
                    }
                    copy.putIfAbsent("ownerId", a.id());
                    out.add(copy);
                }
            }
        }
        return out;
    }

    public List<Map<String, Object>> allSecretDescriptors() {
        List<Map<String, Object>> out = new ArrayList<>();
        for (ActorView a : actorReader.allIndividuals()) {
            if (a.kind() != ActorKind.INDIVIDUAL) continue;
            for (Map<String, Object> s : secretsOfView(a)) {
                Map<String, Object> copy = new LinkedHashMap<>(s);
                copy.put("ownerId", a.id());
                copy.put("ownerName", a.name());
                out.add(copy);
            }
        }
        return out;
    }

    public Map<String, Object> findSecret(String secretId) {
        if (secretId == null || secretId.isBlank()) return null;
        for (Map<String, Object> s : allSecretDescriptors()) {
            if (secretId.equals(String.valueOf(s.get("id")))) return s;
        }
        return null;
    }

    /** 客观授权（委托 SecretAuthorizationPolicy；主数据源为角色级知识日志） */
    public Set<String> authorizedSecretIds(String actorId, SaveState st) {
        return secretAuthorizationPolicy.authorizedSecretIds(actorId, st, allSecretDescriptors());
    }

    public boolean knowsSecret(String actorId, String secretId, SaveState st) {
        return secretAuthorizationPolicy.knowsSecret(actorId, secretId, st, allSecretDescriptors());
    }

    /** 本回合开始前是否已经知道某秘密（用于 learned_secret 关系校验） */
    public boolean knowsSecretBeforeTurn(String actorId, String secretId, SaveState st) {
        return secretAuthorizationPolicy.knowsSecretBeforeTurn(actorId, secretId, st, allSecretDescriptors());
    }

    /** 运行时学到秘密：写入 secretKnowledge 兼容缓存（知识日志由 SecretKnowledgeService 追加） */
    public void addLearnedSecret(SaveState st, String actorId, String secretId) {
        secretStateStore.addKnowledgeCache(st, actorId, secretId);
    }

    public List<Map<String, Object>> relationsOf(String actorId) {
        return actorImpressionResolver.relationsOf(actorId);
    }

    /** 当前印象投影：统一委托 ActorImpressionResolver（优先 data.impressions，缺失按 relations 现算） */
    public Map<String, Object> impressionsOf(String actorId) {
        return actorImpressionResolver.impressionsOf(actorId);
    }

    /** 带存档的当前印象视图：把授权集合中的他人秘密并入对应对象的 knowsSecretIds，避免只能靠 relations 才显示 */
    public Map<String, Object> impressionsOf(String actorId, SaveState st) {
        Map<String, Object> imps = impressionsOf(actorId);
        if (st == null) return imps;
        Set<String> auth = authorizedSecretIds(actorId, st);
        if (auth.isEmpty()) return imps;
        for (Map<String, Object> sec : allSecretDescriptors()) {
            String sid = String.valueOf(sec.get("id"));
            if (!auth.contains(sid)) continue;
            String ownerId = str(sec.get("ownerId"));
            if (ownerId.isBlank() || ownerId.equals(actorId)) continue;
            Object raw = imps.get(ownerId);
            if (!(raw instanceof Map<?, ?> im)) continue;
            Map<String, Object> copy = new LinkedHashMap<>();
            for (Map.Entry<?, ?> e : im.entrySet()) copy.put(String.valueOf(e.getKey()), e.getValue());
            Set<String> known = new LinkedHashSet<>(stringList(copy.get("knowsSecretIds")));
            known.add(sid);
            copy.put("knowsSecretIds", new ArrayList<>(known));
            imps.put(ownerId, copy);
        }
        return imps;
    }

    public Map<String, Object> impressionFor(String observerId, String subjectId) {
        return actorImpressionResolver.impressionFor(observerId, subjectId);
    }

    /** 对方在观察者眼中的称呼（统一委托 ActorDisplayNameResolver，不泄密） */
    public String displayNameFor(String observerId, Actor subject) {
        return actorDisplayNameResolver.displayNameFor(observerId, subject);
    }

    public String displayNameForView(String observerId, ActorView subject) {
        return actorDisplayNameResolver.displayNameFor(observerId, subject);
    }

    /** 公开可观察信息（给其他角色/场景视图用，不含 secret） */
    public Map<String, Object> publicProfile(Actor subject, String observerId) {
        Map<String, Object> pub = publicInfo(subject);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", subject.getId());
        out.put("displayName", displayNameFor(observerId, subject));
        Object role = pub.get("role");
        if (role != null && !String.valueOf(role).isBlank()) out.put("role", String.valueOf(role));
        Object app = pub.get("appearance");
        if (app != null && !String.valueOf(app).isBlank()) out.put("appearance", String.valueOf(app));
        Map<String, Object> im = observerId == null ? null : impressionFor(observerId, subject.getId());
        if (im != null) {
            out.put("attitude", im.getOrDefault("attitude", "neutral"));
            if (im.get("summary") != null) out.put("impression", String.valueOf(im.get("summary")));
        } else {
            out.put("attitude", "unknown");
        }
        return out;
    }

    public Map<String, Object> publicProfileView(ActorView subject, String observerId) {
        Map<String, Object> pub = publicInfoView(subject);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", subject.id());
        out.put("displayName", displayNameForView(observerId, subject));
        Object role = pub.get("role");
        if (role != null && !String.valueOf(role).isBlank()) out.put("role", String.valueOf(role));
        Object app = pub.get("appearance");
        if (app != null && !String.valueOf(app).isBlank()) out.put("appearance", String.valueOf(app));
        Map<String, Object> im = observerId == null ? null : impressionFor(observerId, subject.id());
        if (im != null) {
            out.put("attitude", im.getOrDefault("attitude", "neutral"));
            if (im.get("summary") != null) out.put("impression", String.valueOf(im.get("summary")));
        } else {
            out.put("attitude", "unknown");
        }
        return out;
    }

    /** 追加一条主观认知日志并重新生成当前印象（不覆盖历史；由调用方在事务内 save） */
    public Map<String, Object> appendRelation(Actor observer, Map<String, Object> entry, int turn) {
        if (observer == null || entry == null) return null;
        List<Map<String, Object>> rels = relationsOf(observer.getId());
        Map<String, Object> copy = new LinkedHashMap<>();
        entry.forEach((k, v) -> { if (v != null) copy.put(k, v); });
        copy.putIfAbsent("observer", observer.getId());
        copy.put("turn", turn);
        rels.add(copy);
        Map<String, Object> impressions = CharacterDataSupport.buildImpressions(observer.getId(), rels, turn);
        Map<String, Object> d = observer.getData() == null ? new LinkedHashMap<>() : new LinkedHashMap<>(observer.getData());
        d.put("relations", rels);
        d.put("impressions", impressions);
        observer.setData(d);
        actorRepo.save(observer);
        return copy;
    }

    /** 按角色 id 追加主观认知日志（供只依赖 ActorReader 的读/写协调服务调用，实体读取与保存在本服务内完成） */
    public Map<String, Object> appendRelationByActorId(String actorId, Map<String, Object> entry, int turn) {
        if (actorId == null || actorId.isBlank() || entry == null) return null;
        Actor observer = actorRepo.findById(actorId).orElse(null);
        if (observer == null) return null;
        return appendRelation(observer, entry, turn);
    }

    /** reset：用静态初始认知快照重建 relations/impressions，丢弃运行时新增认知 */
    public void restoreInitialRelations(Actor actor) {
        if (actor == null || actor.getData() == null) return;
        Object init = actor.getData().get("initialRelations");
        if (!(init instanceof List<?>)) return;
        List<Map<String, Object>> rels = CharacterDataSupport.deepCopyList(om, init);
        Map<String, Object> impressions = CharacterDataSupport.buildImpressions(actor.getId(), rels, 0);
        Map<String, Object> d = new LinkedHashMap<>(actor.getData());
        d.put("relations", rels);
        d.put("impressions", impressions);
        actor.setData(d);
        actorRepo.save(actor);
    }

    /** 某个角色是否知道/感知到这条 fact（以 perceived_by 为准；旧数据缺该字段时退回 visible 判断） */
    public static boolean perceivesFact(Actor observer, com.fasterxml.jackson.databind.JsonNode fact) {
        if (observer == null) return false;
        return perceivesFact(observer.getId(), observer.getName(), fact);
    }

    public static boolean perceivesFactView(ActorView observer, com.fasterxml.jackson.databind.JsonNode fact) {
        if (observer == null) return false;
        return perceivesFact(observer.id(), observer.name(), fact);
    }

    private static boolean perceivesFact(String observerId, String observerName, com.fasterxml.jackson.databind.JsonNode fact) {
        if (fact == null || fact.isMissingNode() || fact.isNull()) return false;
        com.fasterxml.jackson.databind.JsonNode pb = fact.path("perceived_by");
        if (pb.isArray()) {
            for (com.fasterxml.jackson.databind.JsonNode n : pb) {
                String v = n.asText("").trim();
                if (v.isEmpty()) continue;
                if (observerId != null && observerId.equals(v)) return true;
                if (observerName != null && observerName.equals(v)) return true;
            }
            return false;
        }
        return !"hidden".equals(fact.path("visible").asText("full"));
    }

    /** 该角色是否完整感知到了沈砚本回合的行动（只有 perceived_by 包含该角色、且对应玩家 fact 为 visible=full 才算） */
    public static boolean perceivesPlayerActionFully(Actor observer, String playerId, com.fasterxml.jackson.databind.JsonNode facts) {
        if (observer == null) return false;
        return perceivesPlayerActionFully(observer.getId(), observer.getName(), playerId, facts);
    }

    public static boolean perceivesPlayerActionFullyView(ActorView observer, String playerId, com.fasterxml.jackson.databind.JsonNode facts) {
        if (observer == null) return false;
        return perceivesPlayerActionFully(observer.id(), observer.name(), playerId, facts);
    }

    private static boolean perceivesPlayerActionFully(String observerId, String observerName, String playerId,
                                                       com.fasterxml.jackson.databind.JsonNode facts) {
        if (playerId == null || playerId.isBlank() || facts == null || !facts.isArray()) return false;
        for (com.fasterxml.jackson.databind.JsonNode f : facts) {
            if (!playerId.equals(f.path("actor").asText(""))) continue;
            if (!"full".equals(f.path("visible").asText("full"))) continue;
            if (perceivesFact(observerId, observerName, f)) return true;
        }
        return false;
    }

    /**
     * 从全局事件摘要中截取“与某角色相关”的分句，避免把同一事件里其他地点/远程通讯的内容灌给该角色。
     * 只保留提到该角色（真名/公开称呼/别名）的分句及其后的无主语补充分句；
     * 一旦分句提到其他角色且没提到本人，就丢弃。没有相关分句时返回空串。
     */
    public String relevantSummaryFor(String actorId, String summary) {
        if (actorId == null || summary == null || summary.isBlank()) return "";
        ActorView self = actorReader.find(actorId).orElse(null);
        if (self == null) return "";
        Set<String> selfTokens = new LinkedHashSet<>();
        addNameTokens(selfTokens, self);
        Set<String> allTokens = new LinkedHashSet<>();
        for (ActorView a : actorReader.allIndividuals()) {
            if (a.kind() == ActorKind.INDIVIDUAL) addNameTokens(allTokens, a);
        }
        if (selfTokens.isEmpty()) return "";
        List<String> keptClauses = new ArrayList<>();
        for (String clause : summary.split("[；;。\\n]+")) {
            String c = clause == null ? "" : clause.trim();
            if (c.isEmpty() || !containsAny(c, selfTokens)) continue;
            // 以分句为单位保留（如果整句与该角色有关就保留完整语义）；
            // 仅在逗号子句“以另一个角色名字开头且不涉及本人”时剥离，避免把别人的远程回报混进来。
            List<String> keptParts = new ArrayList<>();
            for (String rawPart : c.split("(?<=[，,])")) {
                String part = rawPart.trim();
                if (part.isEmpty()) continue;
                String clean = stripTrailingComma(part);
                if (containsAny(part, selfTokens) || !startsWithAny(part, allTokens)) {
                    keptParts.add(clean);
                }
            }
            if (!keptParts.isEmpty()) keptClauses.add(String.join("，", keptParts));
        }
        if (keptClauses.isEmpty()) return "";
        return String.join("；", keptClauses) + "。";
    }

    private static boolean startsWithAny(String text, Set<String> tokens) {
        for (String t : tokens) if (text.startsWith(t)) return true;
        return false;
    }

    private void addNameTokens(Set<String> tokens, ActorView a) {
        if (a == null) return;
        addToken(tokens, a.name());
        Map<String, Object> pub = publicInfoView(a);
        addToken(tokens, pub.get("publicName"));
        Object aliases = pub.get("aliases");
        if (aliases instanceof List<?> l) for (Object o : l) addToken(tokens, o);
        addToken(tokens, secretInfoView(a).get("trueName"));
    }

    private static void addToken(Set<String> tokens, Object v) {
        if (v == null) return;
        String t = String.valueOf(v).trim();
        if (t.length() >= 2) tokens.add(t);
    }

    private static boolean containsAny(String text, Set<String> tokens) {
        for (String t : tokens) if (text.contains(t)) return true;
        return false;
    }

    private static String stripTrailingComma(String s) {
        return s.replaceAll("[，,]+$", "").trim();
    }

    /** 汇总给上下文使用的知识条目（审校/兼容旧接口）：信念 / 组织知识 / 当前印象 / 最近变化 / 亲历事件 / 已知秘密 */
    public List<String> knowledgeLines(String actorId) {
        return knowledgeLines(actorId, null);
    }

    public List<String> knowledgeLines(String actorId, SaveState st) {
        List<String> lines = new ArrayList<>();
        for (Belief b : visibleBeliefs(actorId)) {
            if (b.getText() != null && !b.getText().isBlank()) lines.add("信念：" + b.getText());
        }
        for (String txt : orgKnowledgeTexts(actorId)) lines.add("组织知识：" + txt);

        Map<String, Object> imps = impressionsOf(actorId, st);
        for (Map.Entry<String, Object> en : imps.entrySet()) {
            if (!(en.getValue() instanceof Map<?, ?> im)) continue;
            ActorView subject = actorReader.find(en.getKey()).orElse(null);
            String who = subject == null ? en.getKey() : displayNameForView(actorId, subject);
            String att = im.get("attitude") == null ? "neutral" : String.valueOf(im.get("attitude"));
            String sum = im.get("summary") == null ? "" : String.valueOf(im.get("summary"));
            StringBuilder line = new StringBuilder("印象[").append(who).append("｜").append(att).append("]：").append(sum);
            if (im.get("keyEvents") instanceof List<?> kes && !kes.isEmpty()) {
                Object last = kes.get(kes.size() - 1);
                if (last instanceof Map<?, ?> km && km.get("how") != null) {
                    line.append("（关键：").append(km.get("how")).append("）");
                }
            }
            lines.add(line.toString());
        }
        List<Map<String, Object>> rels = relationsOf(actorId);
        int from = Math.max(0, rels.size() - 3);
        for (int i = from; i < rels.size(); i++) {
            Map<String, Object> r = rels.get(i);
            if (!"seed".equals(String.valueOf(r.get("source"))) && r.get("how") != null) {
                lines.add("认知变化(" + r.getOrDefault("topic", "") + "，" + r.getOrDefault("confidence", "suspected") + ")：" + r.get("how"));
            }
        }
        for (Event e : visibleEvents(actorId, 12)) {
            String rel = relevantSummaryFor(actorId, e.getSummary());
            if (!rel.isBlank()) lines.add("亲历事件：" + rel);
            if (lines.stream().filter(x -> x.startsWith("亲历事件：")).count() >= 6) break;
        }
        Set<String> auth = authorizedSecretIds(actorId, st);
        for (Map<String, Object> s : allSecretDescriptors()) {
            String sid = String.valueOf(s.get("id"));
            if (auth.contains(sid) && s.get("text") != null) lines.add("可引用秘密[" + sid + "]：" + s.get("text"));
        }
        return lines;
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o).trim();
    }

    private static List<String> stringList(Object v) {
        List<String> out = new ArrayList<>();
        if (v instanceof List<?> l) for (Object o : l) if (o != null) out.add(String.valueOf(o));
        return out;
    }

    /** 玩家是否已经知道该角色（用于公开目录/记录员名单过滤） */
    public boolean knownToPlayer(Actor a, SaveState st) {
        if (a == null) return false;
        ActorData data = ActorData.of(a);
        return knownToPlayer(a.getControl(), a.getId(), a.getName(), data.known(), data.transientActor(), st);
    }

    public boolean knownToPlayerView(ActorView a, SaveState st) {
        if (a == null) return false;
        ActorData data = a.data();
        return knownToPlayer(a.control(), a.id(), a.name(), data.known(), data.transientActor(), st);
    }

    private boolean knownToPlayer(Control control, String actorId, String actorName,
                                  boolean known, boolean transientActor, SaveState st) {
        if (control == Control.PLAYER) return true;
        if (st != null && actorId != null && actorId.equals(st.getPlayerId())) return true;
        if (known || transientActor) return true;
        if (st != null) {
            SaveStateData saveData = SaveStateData.of(st);
            if (saveData.party().contains(actorId)) return true;
            if (saveData.npcStatus().containsKey(actorName)) return true;
            Map<String, Object> im = impressionFor(st.getPlayerId(), actorId);
            if (im != null && (Boolean.TRUE.equals(im.get("knowsIdentity")) || im.get("knownAs") != null)) return true;
        }
        return false;
    }
}
