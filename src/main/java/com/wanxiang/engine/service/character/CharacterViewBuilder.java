package com.wanxiang.engine.service.character;

import com.fasterxml.jackson.databind.JsonNode;
import com.wanxiang.engine.domain.actor.Actor;
import com.wanxiang.engine.entity.ActorKind;
import com.wanxiang.engine.entity.ArcNode;
import com.wanxiang.engine.entity.Control;
import com.wanxiang.engine.domain.event.Memory;
import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.entity.Template;
import com.wanxiang.engine.entity.TextBlock;
import com.wanxiang.engine.repo.ArcNodeRepo;
import com.wanxiang.engine.service.store.MemoryStore;
import com.wanxiang.engine.repo.TemplateRepo;
import com.wanxiang.engine.repo.TextBlockRepo;
import com.wanxiang.engine.service.PrivateMessageService;
import com.wanxiang.engine.service.StateData;
import com.wanxiang.engine.service.knowledge.KnowledgeService;
import com.wanxiang.engine.service.knowledge.ObserverTextSanitizer;
import com.wanxiang.engine.service.prompt.PromptLabels;
import com.wanxiang.engine.service.read.ActorReader;
import com.wanxiang.engine.service.read.ActorView;
import com.wanxiang.engine.service.state.ActorData;
import com.wanxiang.engine.service.state.SaveStateData;
import com.wanxiang.engine.service.secret.SecretClaimService;
import com.wanxiang.engine.service.secret.SecretKnowledgeService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 为单个角色构造知识切片（Character Agent 的唯一上下文来源）：
 * - 自己的 public + secret、当前 impressions、相关 relations 变化、亲历事件/Memory、组织知识；
 * - 只包含在场可见角色的公开信息（不包含别人的 secret / GM 真相 / 未解锁事实）。
 * 不调用 LLM，纯数据拼装，可在事务外调用。
 */
@Service
@RequiredArgsConstructor
public class CharacterViewBuilder {

    private final KnowledgeService knowledgeService;
    private final SecretKnowledgeService secretKnowledgeService;
    private final ObserverTextSanitizer observerTextSanitizer;
    private final CharacterMemoryViewBuilder memoryViewBuilder;
    private final ActorReader actorReader;
    private final TextBlockRepo textBlockRepo;
    private final ArcNodeRepo arcNodeRepo;
    private final TemplateRepo templateRepo;
    private final CharacterGoalService characterGoalService;
    private final SecretClaimService secretClaimService;
    private final PrivateMessageService privateMessageService;

    /** 当前在场（可见/可互动）角色：主角 + 随行队友/临时同行者；远程角色不算在场 */
    public Set<String> onSceneActorIds(SaveState st) {
        Set<String> ids = new LinkedHashSet<>();
        if (st == null) return ids;
        String playerId = st.getPlayerId();
        if (playerId != null && !playerId.isBlank()) ids.add(playerId);
        SaveStateData data = SaveStateData.of(st);
        Map<String, Object> pst = data.partyStatus();
        for (String partyId : data.party()) {
            ActorView a = actorReader.find(partyId).orElse(null);
            if (a == null) continue;
            if (isAwayOrRemote(a, pst)) continue;
            ids.add(a.id());
        }
        for (Map.Entry<?, ?> en : pst.entrySet()) {
            if (!(en.getValue() instanceof Map<?, ?> em)) continue;
            ActorView a = actorReader.find(String.valueOf(en.getKey())).orElse(null);
            if (a == null) continue;
            if (a.id().equals(playerId)) continue;
            if ("with".equals(String.valueOf(em.get("mode")))) ids.add(a.id());
        }
        return ids;
    }

    private boolean isAwayOrRemote(ActorView a, Map<?, ?> pst) {
        if (a.control() == Control.PLAYER) return false;
        // 远程支援角色永远不直接露面
        if (isRemoteActorView(a)) return true;
        Object e = pst.get(a.name());
        if (e instanceof Map<?, ?> em) {
            String mode = String.valueOf(em.get("mode"));
            return !"with".equals(mode);
        }
        return false;
    }

    public boolean isRemoteActor(Actor a) {
        return a != null && ActorData.of(a).remote();
    }

    public boolean isRemoteActorView(ActorView a) {
        return a != null && a.remote();
    }

    public Map<String, Object> buildView(SaveState st, Actor observer) {
        return buildView(st, observer, null, true);
    }

    /** 带本回合可见事实的场景视图（默认调用方已确认该角色此刻在场） */
    public Map<String, Object> buildView(SaveState st, Actor observer, JsonNode visibleFacts) {
        return buildView(st, observer, visibleFacts, true);
    }

    /**
     * 带本回合可见事实的场景视图。
     * assumedOnScene=true 表示调用方已确认该角色此刻在场（角色 Agent 只对在场角色调用）；
     * false 时若该角色既不在场名单、也没出现在可见事实里，则 observerOnScene=false：
     * 不把主角所在地点、在场角色、本回合玩家行动/事实发给这个角色。
     */
    public Map<String, Object> buildView(SaveState st, Actor observer, JsonNode visibleFacts, boolean assumedOnScene) {
        return buildView(st, observer, visibleFacts, assumedOnScene, null);
    }

    private static final int MEMORY_SLICE_LIMIT = 3;
    private static final int RECENT_EVENT_LIMIT = 3;
    private static final int SUBJECT_MEMORY_LIMIT = 6;

    /**
     * 带本回合可见事实与可选预取记忆切片的场景视图。
     * memorySlice 为空时按需从数据库筛出与 query 相关的记忆；预取切片会按当前状态重新脱敏。
     */
    public Map<String, Object> buildView(SaveState st, Actor observer, JsonNode visibleFacts, boolean assumedOnScene,
                                         CharacterMemorySlice memorySlice) {
        Map<String, Object> view = new LinkedHashMap<>();
        if (observer == null) return view;
        String observerId = observer.getId();
        Map<String, Object> pub = knowledgeService.publicInfo(observer);
        Map<String, Object> sec = knowledgeService.secretInfo(observer);
        view.put("actorId", observerId);
        view.put("name", observer.getName());
        view.put("publicName", pub.get("publicName"));
        view.put("publicRole", pub.get("role"));
        view.put("trueIdentity", sec.get("trueIdentity"));
        view.put("selfSecrets", knowledgeService.secretsOf(observer));
        view.put("authorizedSecretIds", new ArrayList<>(knowledgeService.authorizedSecretIds(observerId, st)));

        // 自己的私密设定（来自 secret.json → Actor.data / TextBlock）
        ActorData observerData = ActorData.of(observer);
        view.put("persona", sanitizeForObserver(st, observer,
                textBlockRepo.findByOwnerIdAndField(observerId, "persona").map(TextBlock::getContent).orElse("")));
        view.put("examples", sanitizeForObserver(st, observer,
                textBlockRepo.findByOwnerIdAndField(observerId, "examples").map(TextBlock::getContent).orElse("")));
        view.putAll(observerData.cardFields());
        // 角色绑定的文化/出身模板（路人卡多模板：美国人/德国人/英国人等由剧本 templates 数据决定）
        List<Map<String, Object>> templates = templatesFor(st, observer);
        if (!templates.isEmpty()) view.put("templates", templates);
        // 自己的主线/当前打算（从 secret.json 的 agenda 与存档 agendaProgress 读取）
        Map<String, Object> agenda = observerData.agenda();
        if (agenda.get("steps") instanceof List<?> agSteps && !agSteps.isEmpty()) {
            int cur = 0;
            Map<String, Object> ap = SaveStateData.of(st).agendaProgress();
            if (ap.get(observerId) instanceof Map<?, ?> pg) {
                cur = StateData.num(pg.get("step"), 0);
            }
            cur = Math.max(0, Math.min(cur, agSteps.size()));
            Map<String, Object> av = new LinkedHashMap<>();
            av.put("title", sanitizeForObserver(st, observer, agenda.get("title") == null ? "" : String.valueOf(agenda.get("title"))));
            av.put("step", cur);
            av.put("total", agSteps.size());
            if (cur > 0) av.put("lastStep", sanitizeForObserver(st, observer, agendaStepText(agSteps.get(cur - 1))));
            if (cur < agSteps.size()) av.put("nextStep", sanitizeForObserver(st, observer, agendaStepText(agSteps.get(cur))));
            view.put("agenda", av);
        }
        view.put("goals", characterGoalService.activeGoals(st, observerId));
        view.put("pendingProposals", characterGoalService.pendingProposalsFor(st, observerId));
        view.put("sentProposals", characterGoalService.sentProposalsFor(st, observerId));
        view.put("unverifiedClaims", secretClaimService.claimsFor(st, observerId));
        view.put("privateMessages", privateMessageService.pendingFor(st, observerId));
        view.put("sentPrivateMessages", privateMessageService.sentMessagesFor(st, observerId));
        view.put("beliefs", knowledgeService.visibleBeliefs(observerId).stream()
                .map(b -> sanitizeForObserver(st, observer, b.getText())).filter(x -> !x.isBlank()).toList());
        view.put("orgKnowledge", knowledgeService.orgKnowledgeTexts(observerId).stream()
                .map(x -> sanitizeForObserver(st, observer, x)).filter(x -> !x.isBlank()).toList());
        // 记忆切片：预取命中时复用；未命中按需读取。切片内容按当前状态重新脱敏，避免本回合秘密暴露后仍用旧称呼。
        CharacterMemorySlice slice = memorySlice != null ? memorySlice : memoryViewBuilder.buildMemorySlice(st, observer, null);
        List<String> recentEvents = new ArrayList<>();
        for (String rawEvent : slice.recentEvents()) {
            String rel = sanitizeForObserver(st, observer, rawEvent);
            if (!rel.isBlank() && !recentEvents.contains(rel)) recentEvents.add(rel);
        }
        if (recentEvents.size() > RECENT_EVENT_LIMIT) {
            recentEvents = new ArrayList<>(recentEvents.subList(recentEvents.size() - RECENT_EVENT_LIMIT, recentEvents.size()));
        }
        view.put("recentEvents", recentEvents);
        List<String> memories = new ArrayList<>();
        for (String rawMemory : slice.memories()) {
            String note = sanitizeForObserver(st, observer, rawMemory);
            if (!note.isBlank() && !memories.contains(note)) memories.add(note);
            if (memories.size() >= MEMORY_SLICE_LIMIT) break;
        }
        view.put("memories", memories);
        List<String> subjectMemories = new ArrayList<>();
        for (String rawMemory : slice.subjectMemories()) {
            String note = sanitizeForObserver(st, observer, rawMemory);
            if (note.isBlank() || memories.contains(note) || subjectMemories.contains(note)) continue;
            subjectMemories.add(note);
            if (subjectMemories.size() >= SUBJECT_MEMORY_LIMIT) break;
        }
        view.put("subjectMemories", subjectMemories);
        view.put("subjectMemoryName", sanitizeForObserver(st, observer,
                slice.subjectName() == null ? "" : slice.subjectName()));

        // 对其他角色的当前印象（主观），只保留引擎投影里的字段
        Map<String, Object> imps = new LinkedHashMap<>();
        for (Map.Entry<String, Object> en : knowledgeService.impressionsOf(observerId, st).entrySet()) {
            if (en.getKey().equals(observerId) || !(en.getValue() instanceof Map<?, ?> im)) continue;
            ActorView subject = actorReader.find(en.getKey()).orElse(null);
            if (subject == null || subject.kind() != ActorKind.INDIVIDUAL) continue;
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("subjectId", subject.id());
            String knownAs = im.get("knownAs") != null && !String.valueOf(im.get("knownAs")).isBlank()
                    ? String.valueOf(im.get("knownAs")) : knowledgeService.displayNameForView(observerId, subject);
            item.put("knownAs", sanitizeForObserver(st, observer, knownAs));
            item.put("knowsIdentity", Boolean.TRUE.equals(im.get("knowsIdentity")));
            item.put("attitude", val(im, "attitude", "neutral"));
            item.put("summary", sanitizeForObserver(st, observer, val(im, "summary", "")));
            item.put("knowsSecretIds", im.get("knowsSecretIds") instanceof List<?> l ? l : List.of());
            if (im.get("lastEventId") != null) item.put("lastEventId", im.get("lastEventId"));
            if (im.get("keyEvents") instanceof List<?> kes) {
                List<Map<String, Object>> safeEvents = new ArrayList<>();
                for (Object ke : kes) {
                    if (!(ke instanceof Map<?, ?> km)) continue;
                    Map<String, Object> copy = new LinkedHashMap<>();
                    for (Map.Entry<?, ?> e : km.entrySet()) {
                        String key = String.valueOf(e.getKey());
                        Object v = e.getValue();
                        if ("how".equals(key) && v != null) v = sanitizeForObserver(st, observer, String.valueOf(v));
                        copy.put(key, v);
                    }
                    safeEvents.add(copy);
                }
                item.put("keyEvents", safeEvents);
            }
            imps.put(subject.id(), item);
        }
        view.put("impressions", imps);

        // 最近主观认知变化（只给非 seed 的变化记录，附来源事件）
        List<Map<String, Object>> recent = new ArrayList<>();
        List<Map<String, Object>> allRels = knowledgeService.relationsOf(observerId);
        for (int i = Math.max(0, allRels.size() - 5); i < allRels.size(); i++) {
            Map<String, Object> r = allRels.get(i);
            if ("seed".equals(String.valueOf(r.get("source"))) && r.get("how") == null) continue;
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("topic", r.get("topic"));
            item.put("subject", r.get("subject"));
            Object howObj = r.get("how") != null ? r.get("how") : r.get("text");
            item.put("how", howObj == null ? "" : sanitizeForObserver(st, observer, String.valueOf(howObj)));
            item.put("confidence", r.getOrDefault("confidence", "suspected"));
            if (r.get("sourceEventId") != null) item.put("sourceEventId", r.get("sourceEventId"));
            if (r.get("turn") != null) item.put("turn", r.get("turn"));
            if (r.get("subject") != null) {
                ActorView subj = actorReader.find(String.valueOf(r.get("subject"))).orElse(null);
                if (subj != null) item.put("subjectName", knowledgeService.displayNameForView(observerId, subj));
            }
            recent.add(item);
        }
        view.put("recentRelations", recent);

        // 自己已知的他人秘密（客观授权允许引用的）
        List<Map<String, Object>> knownOtherSecrets = new ArrayList<>();
        Set<String> auth = knowledgeService.authorizedSecretIds(observerId, st);
        for (Map<String, Object> s : knowledgeService.allSecretDescriptors()) {
            String sid = String.valueOf(s.get("id"));
            if (!auth.contains(sid) || observerId.equals(String.valueOf(s.get("ownerId")))) continue;
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("ownerId", s.get("ownerId"));
            ActorView owner = actorReader.find(String.valueOf(s.get("ownerId"))).orElse(null);
            item.put("ownerKnownAs", owner == null ? s.get("ownerName") : knowledgeService.displayNameForView(observerId, owner));
            item.put("secretId", sid);
            item.put("text", s.get("text"));
            Map<String, Object> prov = secretKnowledgeService.secretProvenance(observerId, sid, st);
            if (prov.get("source") != null) item.put("source", prov.get("source"));
            if (prov.get("learnedTurn") != null) item.put("learnedTurn", prov.get("learnedTurn"));
            if (prov.get("revealedBy") != null) item.put("revealedBy", prov.get("revealedBy"));
            if (prov.get("revealedByName") != null) item.put("revealedByName", sanitizeForObserver(st, observer, String.valueOf(prov.get("revealedByName"))));
            if (prov.get("how") != null) item.put("how", sanitizeForObserver(st, observer, String.valueOf(prov.get("how"))));
            if (prov.get("eventId") != null) item.put("eventId", prov.get("eventId"));
            if (prov.get("matched") != null) item.put("matched", prov.get("matched"));
            knownOtherSecrets.add(item);
        }
        view.put("knownOtherSecrets", knownOtherSecrets);

        // 场景与在场角色公开视图（他人的 role 用 publicInfo.role，不含真名/秘密）
        Set<String> onScene = new LinkedHashSet<>(onSceneActorIds(st));
        if (assumedOnScene) onScene.add(observerId);
        SaveStateData sceneData = SaveStateData.of(st);
        Map<String, Object> pstForScene = sceneData.partyStatus();
        Map<String, Object> npcStatusForScene = sceneData.npcStatus();
        if (visibleFacts != null && visibleFacts.isArray()) {
            for (JsonNode f : visibleFacts) {
                // 只把该角色实际感知到的 fact 里的在场角色加入可见名单
                if (!KnowledgeService.perceivesFact(observer, f)) continue;
                ActorView fa = actorReader.find(f.path("actor").asText("")).orElse(null);
                if (fa == null || fa.kind() != ActorKind.INDIVIDUAL) continue;
                // 不在场/远程的队友即使出现在事实里（例如远程回报），也不能被当作“眼前能看到的人”
                if (isAwayOrRemote(fa, pstForScene)) continue;
                // 已 captured/dead/left 的角色不应再出现在某人的“眼前可见角色”名单里
                Object fst = npcStatusForScene.get(fa.name());
                if ("captured".equals(fst) || "dead".equals(fst) || "left".equals(fst)) continue;
                onScene.add(fa.id());
            }
        }
        boolean observerOnScene = onScene.contains(observerId);
        view.put("observerOnScene", observerOnScene);
        if (!observerOnScene) onScene.clear();
        view.put("onSceneIds", new ArrayList<>(onScene));
        List<Map<String, Object>> visibleActors = new ArrayList<>();
        for (String id : onScene) {
            if (id.equals(observerId)) continue;
            ActorView other = actorReader.find(id).orElse(null);
            if (other == null) continue;
            Map<String, Object> p = knowledgeService.publicProfileView(other, observerId);
            sanitizeProfileStrings(st, observer, p);
            p.put("onScene", true);
            visibleActors.add(p);
        }
        view.put("visibleActors", visibleActors);

        List<Map<String, Object>> remoteContacts = new ArrayList<>();
        // “不在现场、只能通讯联络的角色”只对主角/队友（同一支队伍）有意义；外部 NPC 不能通过腕表联系主角队友
        List<String> party = SaveStateData.of(st).party();
        boolean observerInParty = observerId.equals(st.getPlayerId()) || party.contains(observerId);
        if (observerInParty && !party.isEmpty()) {
            for (String partyId : party) {
                ActorView a = actorReader.find(partyId).orElse(null);
                if (a == null || a.id().equals(observerId)) continue;
                if (isRemoteActorView(a) || observationAway(a, st)) {
                    Map<String, Object> p = knowledgeService.publicProfileView(a, observerId);
                    sanitizeProfileStrings(st, observer, p);
                    p.put("mode", isRemoteActorView(a) ? "remote" : "away");
                    remoteContacts.add(p);
                }
            }
        }
        view.put("remoteContacts", remoteContacts);

        view.put("time", PromptLabels.get("character_view_builder.003") + st.getDay() + PromptLabels.get("character_view_builder.004") + String.format("%02d:%02d", st.getHour(), st.getMinute()));
        String loc = sceneData.location();
        String locName = loc != null && !loc.isBlank() ? loc
                : actorReader.find(String.valueOf(st.getLocationId())).map(ActorView::name).orElse(String.valueOf(st.getLocationId()));
        // 不再把面向玩家的第二人称 previous narration 当场景塞给角色 Agent：
        // 那会带出玩家内心/速记本内容，也会让不在场角色误以为自己在主角身边。
        view.put("location", observerOnScene ? locName : "");
        view.put("party", party);
        return view;
    }

    /** 按观察者客观授权清理动态文本（未授权秘密关键词/原文、未识破角色真名、未解锁世界事实关键词） */
    private String sanitizeForObserver(SaveState st, Actor observer, String text) {
        return observerTextSanitizer.sanitizeForObserver(st, observer, text);
    }

    /** 清理公开资料视图里的字符串字段（role/displayName/appearance/impression 等） */
    private void sanitizeProfileStrings(SaveState st, Actor observer, Map<String, Object> profile) {
        if (profile == null) return;
        for (String key : List.of("displayName", "publicName", "role", "appearance", "impression", "name")) {
            Object v = profile.get(key);
            if (v instanceof String str && !str.isBlank()) profile.put(key, sanitizeForObserver(st, observer, str));
        }
    }

    private boolean observationAway(ActorView a, SaveState st) {
        Map<String, Object> pst = SaveStateData.of(st).partyStatus();
        Object e = pst.get(a.name());
        return e instanceof Map<?, ?> em && !"with".equals(String.valueOf(em.get("mode")));
    }

    private String currentSceneText(SaveState st) {
        SaveStateData data = SaveStateData.of(st);
        if (data.ending() != null) return PromptLabels.get("character_view_builder.005");
        String last = data.lastScene();
        if (!last.isBlank()) return last;
        String arcId = data.activeArc();
        int ord = data.nodeOrd();
        List<ArcNode> nodes = arcNodeRepo.findByArcIdOrderByOrdAsc(arcId);
        if (ord < nodes.size()) return nodes.get(ord).getScene();
        return "";
    }

    /** 预算超限时使用的轻量视图：保留当前行动/回应所需信息，压缩历史档案块 */
    public Map<String, Object> compactView(Map<String, Object> view) {
        if (view == null) return Map.of();
        Map<String, Object> out = new LinkedHashMap<>(view);
        out.put("sentProposals", pendingOnly(view.get("sentProposals")));
        out.put("sentPrivateMessages", tailList(view.get("sentPrivateMessages"), 2));
        out.put("recentRelations", tailList(view.get("recentRelations"), 1));
        out.put("recentEvents", tailList(view.get("recentEvents"), 2));
        out.put("memories", headList(view.get("memories"), 2));
        out.put("subjectMemories", headList(view.get("subjectMemories"), 2));
        out.put("knownOtherSecrets", headList(view.get("knownOtherSecrets"), 2));
        if (view.get("impressions") instanceof Map<?, ?> imps && view.get("onSceneIds") instanceof List<?> ids) {
            Set<String> keep = new LinkedHashSet<>();
            for (Object id : ids) if (id != null) keep.add(String.valueOf(id));
            Map<Object, Object> filtered = new LinkedHashMap<>();
            for (Map.Entry<?, ?> e : imps.entrySet()) {
                if (keep.contains(String.valueOf(e.getKey()))) filtered.put(e.getKey(), e.getValue());
            }
            if (!filtered.isEmpty()) out.put("impressions", filtered);
        }
        return out;
    }

    private static List<?> pendingOnly(Object raw) {
        if (!(raw instanceof List<?> list)) return List.of();
        List<Object> out = new ArrayList<>();
        for (Object o : list) {
            if (o instanceof Map<?, ?> m && "pending".equals(String.valueOf(m.get("status")))) out.add(o);
        }
        return out;
    }

    private static List<?> tailList(Object raw, int max) {
        if (!(raw instanceof List<?> list)) return List.of();
        int from = Math.max(0, list.size() - max);
        return new ArrayList<>(list.subList(from, list.size()));
    }

    private static List<?> headList(Object raw, int max) {
        if (!(raw instanceof List<?> list)) return List.of();
        return new ArrayList<>(list.subList(0, Math.min(max, list.size())));
    }

    /** 读取角色绑定的模板（data.template 与 actor.templates），并清理其中可能涉及的秘密/未解锁词 */
    private List<Map<String, Object>> templatesFor(SaveState st, Actor observer) {
        List<String> ids = new ArrayList<>();
        String tid = ActorData.of(observer).templateId();
        if (!tid.isBlank()) ids.add(tid);
        if (observer.getTemplates() != null) {
            for (String id : observer.getTemplates()) {
                if (id != null && !id.isBlank() && !ids.contains(id)) ids.add(id);
            }
        }
        List<Map<String, Object>> out = new ArrayList<>();
        for (String id : ids) {
            Template t = templateRepo.findById(id).orElse(null);
            if (t == null) continue;
            Map<String, Object> data = t.getData() == null ? Map.of() : t.getData();
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", t.getId());
            item.put("name", t.getName() == null || t.getName().isBlank() ? t.getId() : t.getName());
            List<String> common = sanitizedStringList(st, observer, data.get("commonKnowledge"));
            if (!common.isEmpty()) item.put("commonKnowledge", common);
            List<Map<String, Object>> worldview = sanitizedWorldview(st, observer, data.get("worldview"));
            if (!worldview.isEmpty()) item.put("worldview", worldview);
            if (data.get("values") instanceof Map<?, ?> vm && !vm.isEmpty()) {
                Map<String, Object> vals = new LinkedHashMap<>();
                for (Map.Entry<?, ?> e : vm.entrySet()) {
                    if (e.getKey() == null || e.getValue() == null) continue;
                    Object v = e.getValue();
                    vals.put(String.valueOf(e.getKey()), v instanceof String s ? sanitizeForObserver(st, observer, s) : v);
                }
                if (!vals.isEmpty()) item.put("values", vals);
            }
            List<String> constraints = sanitizedStringList(st, observer, data.get("constraints"));
            if (!constraints.isEmpty()) item.put("constraints", constraints);
            if (data.get("speech") != null) {
                String speech = sanitizeForObserver(st, observer, String.valueOf(data.get("speech")));
                if (!speech.isBlank()) item.put("speech", speech);
            }
            out.add(item);
        }
        return out;
    }

    private List<String> sanitizedStringList(SaveState st, Actor observer, Object raw) {
        List<String> out = new ArrayList<>();
        if (raw instanceof List<?> list) {
            for (Object o : list) {
                if (o == null) continue;
                String s = sanitizeForObserver(st, observer, String.valueOf(o).trim());
                if (!s.isBlank()) out.add(s);
            }
        } else if (raw instanceof String s && !s.isBlank()) {
            String cleaned = sanitizeForObserver(st, observer, s.trim());
            if (!cleaned.isBlank()) out.add(cleaned);
        }
        return out;
    }

    private List<Map<String, Object>> sanitizedWorldview(SaveState st, Actor observer, Object raw) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (!(raw instanceof List<?> list)) return out;
        for (Object o : list) {
            Map<String, Object> item = new LinkedHashMap<>();
            if (o instanceof Map<?, ?> m) {
                Object textObj = m.get("text");
                String text = textObj == null ? "" : sanitizeForObserver(st, observer, String.valueOf(textObj));
                if (text.isBlank()) continue;
                item.put("text", text);
                if (m.get("certainty") != null) item.put("certainty", m.get("certainty"));
                if (m.get("falsifiable") != null) item.put("falsifiable", m.get("falsifiable"));
                out.add(item);
            } else if (o != null) {
                String text = sanitizeForObserver(st, observer, String.valueOf(o));
                if (!text.isBlank()) {
                    item.put("text", text);
                    out.add(item);
                }
            }
        }
        return out;
    }

    private static String agendaStepText(Object step) {
        if (step instanceof Map<?, ?> m) {
            for (String key : new String[]{"summary", "detail", "text"}) {
                Object v = m.get(key);
                if (v != null && !String.valueOf(v).isBlank()) return String.valueOf(v).trim();
            }
            return "";
        }
        return step == null ? "" : String.valueOf(step).trim();
    }

    private static String val(Map<?, ?> m, String key, String def) {
        Object v = m == null ? null : m.get(key);
        return v == null ? def : String.valueOf(v);
    }

}
