package com.lingdi.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.lingdi.entity.Actor;
import com.lingdi.entity.ActorKind;
import com.lingdi.entity.Control;
import com.lingdi.entity.SaveState;
import com.lingdi.repo.ActorRepo;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** NPC 状态归一化、清洗与“叙事里出现擒拿动作”兜底识别 */
@Slf4j
@Service
@RequiredArgsConstructor
public class NpcStatusService {

    private static final Set<String> STOP_ALIASES = Set.of("女人", "男人", "洋人", "那个人");
    private static final String[] CAPTURE_WORDS = {"制服", "逮捕", "抓获", "擒", "反拧", "按在墙", "扣住腕",
            "押走", "押上", "押进", "押往", "押着", "移交", "塞进轿车", "塞进后座", "塞进车里", "铐"};

    private final ActorRepo actorRepo;
    private final ActorDirectory actorDirectory;

    /** 只认 captured / dead / left / free；模型写了句子则尝试从关键词推断，无法判定就返回 null */
    public String normalizeStatus(String raw) {
        if (raw == null) return null;
        String v = raw.trim().toLowerCase();
        if (v.equals("captured") || v.equals("dead") || v.equals("left") || v.equals("free")) return v;
        if (raw.contains("擒") || raw.contains("被捕") || raw.contains("关押") || raw.contains("制服") || raw.contains("收押")) return "captured";
        if (raw.contains("死")) return "dead";
        if (raw.contains("离开") || raw.contains("离场") || raw.contains("走了") || raw.contains("逃走")) return "left";
        if (raw.contains("释放")) return "free";
        return null;
    }

    /** 清掉非法值，并把同一角色的真名/别名/公开称呼重复条目合并成规范名一条 */
    public void sanitizeNpcStatus(SaveState st) {
        if (!(st.getData().get("npcStatus") instanceof Map<?, ?> old)) return;
        Map<String, Object> clean = new java.util.LinkedHashMap<>();
        for (Map.Entry<?, ?> e : old.entrySet()) {
            String rawKey = String.valueOf(e.getKey());
            String v = normalizeStatus(String.valueOf(e.getValue()));
            if (v == null) continue;
            Actor a = actorDirectory.find(rawKey);
            if (a != null && isPartyMember(st, a.getId()) && "left".equals(v)) continue;
            String key = a != null ? a.getName() : rawKey;
            clean.merge(key, v, (x, y) -> higherPriority(String.valueOf(x), String.valueOf(y)));
        }
        st.getData().put("npcStatus", clean);
    }

    private static String higherPriority(String a, String b) {
        return rankStatus(a) >= rankStatus(b) ? a : b;
    }

    private static int rankStatus(String s) {
        return switch (s) {
            case "dead" -> 4;
            case "captured" -> 3;
            case "left" -> 2;
            case "free" -> 1;
            default -> 0;
        };
    }

    private boolean isPartyMember(SaveState st, String actorId) {
        return st.getData().get("party") instanceof List<?> party
                && party.stream().anyMatch(id -> actorId.equals(String.valueOf(id)));
    }

    /** 应用本回合 npc_status：先兜底识别叙事里的擒拿，再落模型显式给出的状态 */
    public void applyNpcStatus(SaveState st, JsonNode npcStatus, String narration) {
        autoDetectCaptures(st, narration);
        if (npcStatus != null && npcStatus.isObject()) {
            Map<String, Object> status = StateData.map(st, "npcStatus");
            npcStatus.fields().forEachRemaining(e -> {
                String v = normalizeStatus(e.getValue().asText(""));
                if (v == null) {
                    log.warn("忽略非法 npc_status 取值：{}={}", e.getKey(), e.getValue().asText(""));
                    return;
                }
                Actor target = actorDirectory.find(e.getKey());
                if (target != null && actorDirectory.isRemote(target) && !"free".equals(v)) {
                    log.warn("忽略远程角色的物理状态变更：{}={}", e.getKey(), v);
                    return;
                }
                if (target != null && isPartyMember(st, target.getId()) && "left".equals(v)) {
                    log.warn("忽略正式队友的 npcStatus=left（位置状态请走 party_status）：{}", e.getKey());
                    return;
                }
                status.put(target != null ? target.getName() : actorDirectory.canonicalName(e.getKey()), v);
            });
            st.getData().put("npcStatus", status);
        }
        // 合并可能的别名/公开称呼重复条目（例如 灰狼 与 拎旧皮箱的洋人）
        sanitizeNpcStatus(st);
    }

    /** 兜底：叙事里同一句出现“角色名/别名 + 擒拿动作词”，就登记为 captured（模型漏写 npc_status 时用） */
    public void autoDetectCaptures(SaveState st, String narration) {
        if (narration == null || narration.isBlank()) return;
        Map<String, Object> status = StateData.map(st, "npcStatus");
        java.util.Set<String> partyIds = new java.util.HashSet<>();
        if (st.getData().get("party") instanceof java.util.List<?> pl) {
            for (Object id : pl) partyIds.add(String.valueOf(id));
        }
        String[] sentences = narration.split("[。！？!?\\n]");
        for (Actor a : actorRepo.findAll()) {
            if (a.getKind() != ActorKind.INDIVIDUAL || a.getControl() != Control.AI) continue;
            // 队友/远程角色不会被叙事里的擒拿词误判为被擒，也不参与自动识别
            if (partyIds.contains(a.getId()) || actorDirectory.isRemote(a)) continue;
            String name = a.getName();
            Object cur = status.get(name);
            if ("captured".equals(cur) || "dead".equals(cur) || "left".equals(cur)) continue;
            List<String> aliases = new ArrayList<>();
            aliases.add(name);
            Object al = a.getData().get("aliases");
            if (al instanceof List<?> ll) for (Object o : ll) {
                String al1 = String.valueOf(o);
                if (!STOP_ALIASES.contains(al1)) aliases.add(al1);
            }
            // 公开称呼也要参与兜底识别（例如“拎旧皮箱的洋人”“红围巾女人”）
            Object pn = a.getData().get("publicName");
            if (pn != null && !String.valueOf(pn).isBlank() && !STOP_ALIASES.contains(String.valueOf(pn))) {
                aliases.add(String.valueOf(pn));
            }
            if (a.getData().get("publicInfo") instanceof Map<?, ?> pi && pi.get("publicName") != null) {
                String ppn = String.valueOf(pi.get("publicName"));
                if (!ppn.isBlank() && !STOP_ALIASES.contains(ppn)) aliases.add(ppn);
            }
            boolean hit = false;
            // 只在同一句内匹配「角色名/非泛化别名 + 擒拿动作词」，避免相邻句误伤在场旁观者
            for (String sent : sentences) {
                if (aliases.stream().noneMatch(sent::contains)) continue;
                if (Arrays.stream(CAPTURE_WORDS).anyMatch(sent::contains)) { hit = true; break; }
            }
            if (hit) status.put(name, "captured");
        }
        st.getData().put("npcStatus", status);
    }
}
