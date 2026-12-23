package com.wanxiang.engine.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanxiang.engine.entity.Actor;
import com.wanxiang.engine.entity.ActorKind;
import com.wanxiang.engine.entity.Arc;
import com.wanxiang.engine.entity.ArcClue;
import com.wanxiang.engine.entity.ArcNode;
import com.wanxiang.engine.entity.Control;
import com.wanxiang.engine.entity.Event;
import com.wanxiang.engine.entity.Memory;
import com.wanxiang.engine.entity.SaveState;
import com.wanxiang.engine.repo.ActorRepo;
import com.wanxiang.engine.repo.ArcClueRepo;
import com.wanxiang.engine.repo.ArcNodeRepo;
import com.wanxiang.engine.repo.ArcRepo;
import com.wanxiang.engine.repo.EventActorRepo;
import com.wanxiang.engine.repo.EventRepo;
import com.wanxiang.engine.repo.MemoryRepo;
import com.wanxiang.engine.repo.SaveRepo;
import com.wanxiang.engine.service.PrivateMessageService;
import com.wanxiang.engine.service.SideQuestService;
import com.wanxiang.engine.service.character.CharacterGoalService;
import com.wanxiang.engine.service.knowledge.KnowledgeService;
import com.wanxiang.engine.service.state.ActorData;
import com.wanxiang.engine.service.state.SaveStateData;
import com.wanxiang.engine.service.turn.TurnPipeline;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 玩家视角只读接口：状态、元信息、事实/线索、印象、场面、记忆与事件日志。 */
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class PlayerReadController {

    private final SaveRepo saveRepo;
    private final ActorRepo actorRepo;
    private final EventRepo eventRepo;
    private final EventActorRepo eventActorRepo;
    private final MemoryRepo memoryRepo;
    private final ArcNodeRepo arcNodeRepo;
    private final ArcClueRepo arcClueRepo;
    private final ArcRepo arcRepo;
    private final ObjectMapper om;
    private final KnowledgeService knowledgeService;
    private final SideQuestService sideQuestService;
    private final CharacterGoalService characterGoalService;
    private final PrivateMessageService privateMessageService;
    private final MemoryResponseAssembler memoryResponseAssembler;

    @GetMapping("/state")
    public Map<String, Object> state() {
        SaveState st = saveRepo.findById(TurnPipeline.SLOT).orElse(null);
        Map<String, Object> m = new LinkedHashMap<>();
        if (st != null) {
            m.put("slot", st.getSlot());
            m.put("clock", Map.of("day", st.getDay(), "hour", st.getHour(), "minute", st.getMinute()));
            m.put("location", st.getLocationId());
            m.put("playerId", st.getPlayerId());
            // 只返回玩家可见字段，不暴露 lastFacts/initialBeliefs/threatProgress 等 GM 内部状态
            m.put("data", SaveStateData.of(st).playerVisibleData());
            m.putAll(characterGoalService.publicPlayerState(st));
            m.putAll(privateMessageService.publicPlayerState(st));
        }
        m.put("actors", actorRepo.count());
        m.put("events", eventRepo.count());
        m.put("memories", memoryRepo.count());
        return m;
    }

    /** 前端展示用的剧本元信息：标题、节点总数、地区名、结局文案（均来自剧本数据，不写死在页面里） */
    @GetMapping("/meta")
    public Map<String, Object> meta() {
        SaveState st = saveRepo.findById(TurnPipeline.SLOT).orElse(null);
        Map<String, Object> m = new LinkedHashMap<>();
        SaveStateData data = st == null ? null : SaveStateData.of(st);
        String arcId = data == null ? "" : data.activeArc();
        m.put("name", data == null ? "" : data.scenarioName());
        List<ArcNode> nodes = arcId.isBlank() ? List.of() : arcNodeRepo.findByArcIdOrderByOrdAsc(arcId);
        m.put("nodes", nodes.size());
        Map<String, String> locations = new LinkedHashMap<>();
        Map<String, String> regionParents = new LinkedHashMap<>();
        for (Actor a : actorRepo.findByKind(ActorKind.REGION)) {
            locations.put(a.getId(), a.getName());
            String pid = ActorData.of(a).parentId();
            if (!pid.isBlank()) regionParents.put(a.getId(), pid);
        }
        m.put("locations", locations);
        // 地区层级：id -> parentId，供玩家界面展示 浙江 › 温州 › 鹿城 面包屑
        m.put("regionParents", regionParents);
        Map<String, String> endings = new LinkedHashMap<>();
        if (!arcId.isBlank()) arcRepo.findById(arcId).ifPresent(arc -> {
            if (arc.getData().get("endings") instanceof List<?> list) {
                for (Object o : list) {
                    if (!(o instanceof Map<?, ?> em) || em.get("id") == null) continue;
                    String id = String.valueOf(em.get("id"));
                    endings.put(id, em.get("text") == null ? id : String.valueOf(em.get("text")));
                }
            }
        });
        m.put("endings", endings);
        return m;
    }

    /** 玩家可见的事实层：已确立事实、已解锁线索、物品、人物、敌方动向 */
    @GetMapping("/facts")
    public Map<String, Object> facts() {
        SaveState st = saveRepo.findById(TurnPipeline.SLOT).orElseThrow(() -> new IllegalStateException("No save found"));
        SaveStateData data = SaveStateData.of(st);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("facts", data.facts());
        out.put("inventory", data.inventory());
        String arcId = data.activeArc();
        List<Map<String, Object>> clues = new ArrayList<>();
        if (!arcId.isBlank()) {
            for (ArcClue c : arcClueRepo.findByArcId(arcId)) {
                if (c.isUnlocked()) clues.add(Map.of("id", c.getId(), "content", c.getContent()));
            }
        }
        out.put("clues", clues);

        // 人物：只列玩家已知/队伍/临时同行者，未识破的反派等不返回
        Map<?, ?> status = data.npcStatus();
        java.util.Set<String> partyIds = new java.util.HashSet<>(data.party());
        List<Map<String, Object>> people = new ArrayList<>();
        for (Actor a : actorRepo.findAll()) {
            if (a.getKind() != ActorKind.INDIVIDUAL) continue;
            ActorData actorData = ActorData.of(a);
            boolean known = actorData.known();
            boolean transientActor = actorData.transientActor();
            if (!known && a.getControl() != Control.PLAYER && !partyIds.contains(a.getId()) && !transientActor) continue;
            Map<String, Object> p = new LinkedHashMap<>();
            String peopleObserver = st.getPlayerId() == null ? "" : st.getPlayerId();
            p.put("name", peopleObserver.isBlank() ? a.getName() : knowledgeService.displayNameFor(peopleObserver, a));
            p.put("aliases", actorData.aliases());
            Object stv = status.get(a.getName());
            p.put("status", stv == null ? (a.getControl() == Control.PLAYER ? "player" : "free") : stv);
            p.put("transient", transientActor);
            people.add(p);
        }
        out.put("people", people);

        // 敌方动向
        List<Map<String, Object>> threats = new ArrayList<>();
        Arc arc = arcId.isBlank() ? null : arcRepo.findById(arcId).orElse(null);
        Map<?, ?> prog = data.threatProgress();
        if (arc != null && arc.getData().get("threats") instanceof List<?> tl) {
            for (Object o : tl) {
                if (!(o instanceof Map<?, ?> tm)) continue;
                String name = String.valueOf(tm.get("name"));
                boolean threatKnown = actorRepo.findByName(name)
                        .map(a -> ActorData.of(a).known())
                        .orElse(false);
                if (!threatKnown) continue;
                List<?> steps = tm.get("steps") instanceof List<?> sl ? sl : List.of();
                int step = 0;
                if (prog.get(name) instanceof Map<?, ?> pm && pm.get("step") instanceof Number n) step = n.intValue();
                Map<String, Object> t = new LinkedHashMap<>();
                t.put("name", name);
                t.put("step", step);
                t.put("total", steps.size());
                t.put("current", step > 0 && step - 1 < steps.size() ? String.valueOf(steps.get(step - 1)) : "尚未启动");
                t.put("next", step < steps.size() ? String.valueOf(steps.get(step)) : "");
                if (tm.get("places") instanceof List<?> pl && !pl.isEmpty()) {
                    t.put("place", pl.get(Math.min(step, pl.size() - 1)));
                }
                Object stt = status.get(name);
                t.put("status", stt == null ? "free" : stt);
                threats.add(t);
            }
        }
        out.put("threats", threats);
        out.put("sideQuests", sideQuestService.publicQuests(st));
        return out;
    }

    /** 玩家视角的当前人物印象：只返回主角自己的 impressions 投影，不返回其他角色的认知 */
    @GetMapping("/impressions")
    public Map<String, Object> impressions() {
        SaveState st = saveRepo.findById(TurnPipeline.SLOT).orElseThrow(() -> new IllegalStateException("No save found"));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("observer", st.getPlayerId());
        out.put("impressions", knowledgeService.impressionsOf(st.getPlayerId(), st));
        return out;
    }

    @GetMapping("/scene")
    public Map<String, Object> scene() throws Exception {
        SaveState st = saveRepo.findById(TurnPipeline.SLOT).orElseThrow(() -> new IllegalStateException("No save found"));
        SaveStateData data = SaveStateData.of(st);
        String arcId = data.activeArc();
        int ord = data.nodeOrd();
        int turnNo = data.turnNo();
        String ending = data.ending();
        List<ArcNode> nodes = arcId.isBlank() ? List.of() : arcNodeRepo.findByArcIdOrderByOrdAsc(arcId);
        ArcNode n = ord >= 0 && ord < nodes.size() ? nodes.get(ord) : null;

        Map<String, Object> m = new LinkedHashMap<>();
        m.put("turnNo", turnNo);
        m.put("finished", ending != null || n == null);
        if (ending != null) {
            m.put("ending", ending);
        } else if (n == null) {
            m.put("ending", "");
        }
        if (n != null) m.put("nodeId", n.getId());

        // 页面刷新/切换剧本后恢复近期对话（最多最近 20 回合，只含公开的玩家输入/叙事/选项/时间）
        List<Map<String, Object>> history = data.recentTurns();
        m.put("history", history);

        if (turnNo > 0) {
            // 已开始的存档：当前场面必须是上一回合的叙事与选项，不能再返回开局节点场景/初始选项
            String last = data.lastNarration();
            if (last.isBlank()) last = data.lastScene();
            m.put("scene", last);
            m.put("narration", last);
            List<Map<String, Object>> lastOptions = data.lastOptions();
            m.put("options", lastOptions);
            m.put("legacyNoOptions", lastOptions.isEmpty() && history.isEmpty());
            return m;
        }

        // 第 0 回合：显示开局节点场景与参考选项
        m.put("scene", n == null ? "" : n.getScene());
        m.put("narration", n == null ? "" : n.getScene());
        List<Map<String, String>> options = new ArrayList<>();
        if (n != null && n.getRaw() != null) {
            for (JsonNode o : om.readTree(n.getRaw())) {
                options.add(Map.of("kind", o.path("kind").asText("talk"), "text", o.path("text").asText()));
            }
        }
        m.put("options", options);
        return m;
    }

    @GetMapping("/memories")
    public List<Map<String, Object>> memories(@RequestParam(required = false) String actorId) {
        SaveState st = saveRepo.findById(TurnPipeline.SLOT).orElseThrow(() -> new IllegalStateException("No save found"));
        String playerId = st.getPlayerId();
        String playerName = actorRepo.findById(playerId).map(Actor::getName).orElse(playerId);
        // 公开接口只返回主角自己的记忆，避免把 NPC 的主观记忆/秘密通过 actorId 参数泄露出去
        if (actorId != null && !actorId.isBlank() && !actorId.equals(playerId) && !actorId.equals(playerName)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You can only view the protagonist's own memories");
        }
        List<Memory> list = memoryRepo.findByActorIdOrderBySalienceDesc(playerId);
        return memoryResponseAssembler.toViews(list);
    }

    @GetMapping("/events")
    public List<Map<String, Object>> events() {
        SaveState st = saveRepo.findById(TurnPipeline.SLOT).orElse(null);
        String playerId = st == null ? null : st.getPlayerId();
        java.util.Set<String> visible = new java.util.HashSet<>();
        if (playerId != null && !playerId.isBlank()) {
            for (var ea : eventActorRepo.findByActorId(playerId)) visible.add(ea.getEventId());
        }
        return eventRepo.findAllByOrderByDayDescHourDescMinuteDesc().stream()
                .filter(e -> visible.contains(e.getId()))
                .map(e -> Map.<String, Object>of("id", e.getId(), "day", e.getDay(), "hour", e.getHour(),
                        "minute", e.getMinute(), "summary", e.getSummary()))
                .toList();
    }
}
