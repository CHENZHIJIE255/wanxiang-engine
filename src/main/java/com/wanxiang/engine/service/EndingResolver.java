package com.wanxiang.engine.service;

import com.wanxiang.engine.domain.arc.Arc;
import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.service.store.ArcStore;
import com.wanxiang.engine.service.state.ArcData;
import com.wanxiang.engine.service.state.SaveStateData;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

/** 结局推导：完全由 arc.data.endings 的规则表驱动（flag / npc / threat 三类原语） */
@Service
@RequiredArgsConstructor
public class EndingResolver {

    private final ArcStore arcStore;

    public String deriveEnding(String arcId, SaveState st) {
        Arc arc = arcStore.findArcById(arcId).orElse(null);
        if (arc == null) return null;
        ArcData arcData = ArcData.of(arc);
        List<Map<String, Object>> endings = arcData.endings();
        if (endings.isEmpty()) return null;
        SaveStateData stateData = SaveStateData.of(st);
        Map<String, Object> flags = stateData.flags();
        Map<String, Object> status = stateData.npcStatus();
        List<Map<String, Object>> threats = arcData.threats();
        Map<String, Object> prog = stateData.threatProgress();
        for (Object eo : endings) {
            if (!(eo instanceof Map<?, ?> e)) continue;
            if (!(e.get("rules") instanceof List<?> rules) || rules.isEmpty()) continue;
            boolean any = "any".equals(String.valueOf(e.get("match")));
            boolean match = !any;
            for (Object ro : rules) {
                if (!(ro instanceof Map<?, ?> r)) continue;
                boolean ok = evalRule(r, flags, status, threats, prog);
                if (any && ok) { match = true; break; }
                if (!any && !ok) { match = false; break; }
            }
            if (match) return String.valueOf(e.get("id"));
        }
        return null;
    }

    /**
     * 校验模型写入的结局 flag 是否有本回合证据：
     * 规则里可声明 evidenceAny / evidenceAll（关键词组），没有声明则默认信任。
     * 返回被证据支持的 flag 集合。
     */
    public java.util.Set<String> supportedFlags(String arcId, java.util.Collection<String> flagKeys, String evidenceText) {
        java.util.Set<String> wanted = new java.util.HashSet<>(flagKeys);
        java.util.Set<String> supported = new java.util.HashSet<>();
        Arc arc = arcStore.findArcById(arcId).orElse(null);
        if (arc == null) {
            supported.addAll(wanted);
            return supported;
        }
        List<Map<String, Object>> endings = ArcData.of(arc).endings();
        if (endings.isEmpty()) {
            supported.addAll(wanted);
            return supported;
        }
        String text = evidenceText == null ? "" : evidenceText;
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (Object eo : endings) {
            if (!(eo instanceof Map<?, ?> e) || !(e.get("rules") instanceof List<?> rules)) continue;
            for (Object ro : rules) {
                if (!(ro instanceof Map<?, ?> r) || r.get("flag") == null) continue;
                String key = String.valueOf(r.get("flag"));
                if (!wanted.contains(key)) continue;
                seen.add(key);
                if (evidenceMatched(r, text)) supported.add(key);
            }
        }
        for (String key : wanted) if (!seen.contains(key)) supported.add(key);
        return supported;
    }

    private boolean evidenceMatched(Map<?, ?> rule, String text) {
        boolean declared = false;
        Object any = rule.get("evidenceAny");
        if (any != null) {
            declared = true;
            boolean ok = false;
            if (any instanceof List<?> al) {
                for (Object o : al) if (text.contains(String.valueOf(o))) { ok = true; break; }
            } else {
                ok = text.contains(String.valueOf(any));
            }
            if (!ok) return false;
        }
        Object all = rule.get("evidenceAll");
        if (all instanceof List<?> groups) {
            declared = true;
            for (Object g : groups) {
                boolean groupOk = false;
                if (g instanceof List<?> gl) {
                    for (Object o : gl) if (text.contains(String.valueOf(o))) { groupOk = true; break; }
                } else {
                    groupOk = text.contains(String.valueOf(g));
                }
                if (!groupOk) return false;
            }
        }
        return !declared || true;
    }

    /** 规则原语：{"flag":"x"}、{"npc":"名字","in":["captured"]}、{"threat":"名字","completed":true} */
    boolean evalRule(Map<?, ?> r, Map<String, Object> flags, Map<String, Object> status,
                     List<Map<String, Object>> threats, Map<?, ?> prog) {
        if (r.get("flag") != null) {
            String key = String.valueOf(r.get("flag"));
            boolean v = isTrue(flags.get(key));
            Object eq = r.get("equals");
            return eq == null ? v : Boolean.parseBoolean(String.valueOf(eq)) == v;
        }
        if (r.get("npc") != null) {
            String name = String.valueOf(r.get("npc"));
            String cur = status.get(name) == null ? "free" : String.valueOf(status.get(name));
            Object in = r.get("in");
            if (in instanceof List<?> il) return il.stream().map(String::valueOf).anyMatch(cur::equals);
            return cur.equals(String.valueOf(in));
        }
        if (r.get("threat") != null) {
            String name = String.valueOf(r.get("threat"));
            boolean completed = false;
            if (threats != null && !threats.isEmpty() && prog.get(name) instanceof Map<?, ?> pm) {
                for (Map<String, Object> tm : threats) {
                    if (!name.equals(String.valueOf(tm.get("name")))) continue;
                    int total = tm.get("steps") instanceof List<?> sl ? sl.size() : 0;
                    int step = pm.get("step") instanceof Number n ? n.intValue() : 0;
                    completed = total > 0 && step >= total;
                }
            }
            Object want = r.get("completed");
            return want == null ? completed : Boolean.parseBoolean(String.valueOf(want)) == completed;
        }
        return false;
    }

    private boolean isTrue(Object v) {
        return Boolean.TRUE.equals(v) || "true".equalsIgnoreCase(String.valueOf(v));
    }
}
