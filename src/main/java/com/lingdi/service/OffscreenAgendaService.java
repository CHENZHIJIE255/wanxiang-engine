package com.lingdi.service;

import com.lingdi.entity.Actor;
import com.lingdi.entity.ActorKind;
import com.lingdi.entity.Control;
import com.lingdi.entity.Event;
import com.lingdi.entity.EventActor;
import com.lingdi.entity.EventRole;
import com.lingdi.entity.Memory;
import com.lingdi.entity.SaveState;
import com.lingdi.entity.Scope;
import com.lingdi.repo.ActorRepo;
import com.lingdi.repo.EventActorRepo;
import com.lingdi.repo.EventRepo;
import com.lingdi.repo.MemoryRepo;
import com.lingdi.service.prompt.PromptLabels;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 不在场角色的自主主线推进（零 LLM 成本、数据驱动）：
 * - 每个 AI 角色可在 secret.json 的 data.agenda 配置自己的主线步骤与每步耗时；
 * - 角色不在当前场景时，按本回合流逝的时间推进自己的 agenda，生成只属于该角色的幕后事件与记忆；
 * - 角色本回合在场/正在与主角互动时暂停幕后推进；
 * - captured/dead 冻结，left 仍可在幕后继续；
 * - 产生的 offscreenNotices 只给事实层作为世界背景（可用可不用，不得直接泄露给不在场的人）。
 * 这样不在场角色不会停在原地等玩家，而是按自己的目标继续行动。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OffscreenAgendaService {

    private final ActorRepo actorRepo;
    private final EventRepo eventRepo;
    private final EventActorRepo eventActorRepo;
    private final MemoryRepo memoryRepo;
    private final IdGen idGen;

    private static final int MAX_NOTICES = 12;

    /** 推进不在场角色的个人主线；返回本回合推进的步数 */
    public int advance(SaveState st, int minutes, Set<String> engagedActorIds) {
        if (st == null || minutes <= 0 || st.getData().get("ending") != null) return 0;
        Map<String, Object> progress = StateData.map(st, "agendaProgress");
        List<String> notices = StateData.stringList(st, "offscreenNotices");
        Map<String, Object> status = StateData.map(st, "npcStatus");
        Set<String> engaged = engagedActorIds == null ? Set.of() : engagedActorIds;
        int advanced = 0;

        for (Actor actor : actorRepo.findAll()) {
            if (actor.getKind() != ActorKind.INDIVIDUAL || actor.getControl() != Control.AI) continue;
            if (engaged.contains(actor.getId())) continue;
            Object stt = status.get(actor.getName());
            if ("captured".equals(stt) || "dead".equals(stt)) continue;
            Object agendaObj = actor.getData() == null ? null : actor.getData().get("agenda");
            if (!(agendaObj instanceof Map<?, ?> agenda)) continue;
            List<?> steps = agenda.get("steps") instanceof List<?> l ? l : List.of();
            if (steps.isEmpty()) continue;
            int perStep = (int) Math.max(5, Math.round(
                    (agenda.get("hoursPerStep") instanceof Number n ? n.doubleValue() : 2.0) * 60));

            Map<String, Object> ap = new LinkedHashMap<>();
            if (progress.get(actor.getId()) instanceof Map<?, ?> old) {
                for (Map.Entry<?, ?> e : old.entrySet()) ap.put(String.valueOf(e.getKey()), e.getValue());
            }
            int step = StateData.num(ap.get("step"), 0);
            if (step >= steps.size()) continue;
            int mins = StateData.num(ap.get("minutes"), 0) + minutes;
            boolean changed = false;

            while (mins >= perStep && step < steps.size()) {
                mins -= perStep;
                step++;
                String summary = stepSummary(steps.get(step - 1));
                if (summary.isBlank()) { changed = true; continue; }
                String eventSummary = PromptLabels.get("offscreen_agenda.001") + actor.getName() + PromptLabels.get("offscreen_agenda.002") + summary;
                if (eventSummary.length() > 1000) eventSummary = eventSummary.substring(0, 1000);
                Event event = Event.builder().id(idGen.next("e"))
                        .day(st.getDay()).hour(st.getHour()).minute(st.getMinute())
                        .summary(eventSummary).importance(0.55).scope(Scope.LOCAL)
                        .turnNo(StateData.turnNo(st) + 1).build();
                eventRepo.save(event);
                eventActorRepo.save(EventActor.builder().eventId(event.getId()).actorId(actor.getId())
                        .role(EventRole.ACTOR).build());
                memoryRepo.save(Memory.builder().id(idGen.next("m")).actorId(actor.getId()).eventId(event.getId())
                        .note(PromptLabels.get("offscreen_agenda.003") + summary).emotion(PromptLabels.get("offscreen_agenda.004")).salience(0.55)
                        .day(st.getDay()).hour(st.getHour()).minute(st.getMinute()).important(false)
                        .kind("offscreen").turnNo(StateData.turnNo(st) + 1).build());
                notices.add(PromptLabels.get("offscreen_agenda.005") + actor.getName() + PromptLabels.get("offscreen_agenda.006") + summary + PromptLabels.get("offscreen_agenda.007"));
                changed = true;
                advanced++;
            }
            if (changed) ap.put("lastTurn", StateData.turnNo(st) + 1);
            ap.put("step", step);
            ap.put("minutes", mins);
            progress.put(actor.getId(), ap);
        }

        if (notices.size() > MAX_NOTICES) {
            notices = new ArrayList<>(notices.subList(notices.size() - MAX_NOTICES, notices.size()));
        }
        st.getData().put("agendaProgress", progress);
        st.getData().put("offscreenNotices", notices);
        return advanced;
    }

    /** 在场互动中，角色 Agent 明确表示本回合推进了自己的下一步主线：手动推进 1 步（不影响其他角色） */
    @SuppressWarnings("unchecked")
    public int advanceForActor(SaveState st, String actorId) {
        if (st == null || actorId == null || st.getData().get("ending") != null) return 0;
        Actor actor = actorRepo.findById(actorId).orElse(null);
        if (actor == null || actor.getData() == null) return 0;
        Object agendaObj = actor.getData().get("agenda");
        if (!(agendaObj instanceof Map<?, ?> agenda)) return 0;
        List<?> steps = agenda.get("steps") instanceof List<?> l ? l : List.of();
        if (steps.isEmpty()) return 0;
        Map<String, Object> progress = StateData.map(st, "agendaProgress");
        Map<String, Object> ap = new LinkedHashMap<>();
        if (progress.get(actorId) instanceof Map<?, ?> old) {
            for (Map.Entry<?, ?> e : old.entrySet()) ap.put(String.valueOf(e.getKey()), e.getValue());
        }
        int step = StateData.num(ap.get("step"), 0);
        if (step >= steps.size()) return 0;
        ap.put("step", step + 1);
        ap.put("lastTurn", StateData.turnNo(st) + 1);
        progress.put(actorId, ap);
        st.getData().put("agendaProgress", progress);
        return 1;
    }

    private static String stepSummary(Object step) {
        if (step instanceof Map<?, ?> m) {
            for (String key : new String[]{"summary", "detail", "text"}) {
                Object v = m.get(key);
                if (v != null && !String.valueOf(v).isBlank()) return String.valueOf(v).trim();
            }
            return "";
        }
        return step == null ? "" : String.valueOf(step).trim();
    }
}
