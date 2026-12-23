package com.wanxiang.engine.web;

import com.wanxiang.engine.entity.Memory;
import com.wanxiang.engine.service.MemoryMetadataService;
import com.wanxiang.engine.service.read.ActorReader;
import com.wanxiang.engine.service.read.ActorView;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 记忆响应组装器：Controller 只做权限/参数，响应字段映射集中在这里保持稳定。 */
@Component
@RequiredArgsConstructor
public class MemoryResponseAssembler {

    private final ActorReader actorReader;

    public List<Map<String, Object>> toViews(List<Memory> list) {
        Map<String, String> names = new HashMap<>();
        java.util.List<ActorView> all = new ArrayList<>();
        all.addAll(actorReader.allIndividuals());
        all.addAll(actorReader.regions());
        all.addAll(actorReader.factions());
        all.forEach(a -> names.put(a.id(), a.name()));
        List<Map<String, Object>> out = new ArrayList<>();
        if (list == null) return out;
        for (Memory m : list) {
            Map<String, Object> o = new LinkedHashMap<>();
            o.put("id", m.getId());
            o.put("actor", names.getOrDefault(m.getActorId(), m.getActorId()));
            o.put("actorId", m.getActorId());
            o.put("note", m.getNote());
            o.put("emotion", m.getEmotion());
            o.put("salience", m.getSalience());
            o.put("time", String.format("第%d天 %02d:%02d", m.getDay(), m.getHour(), m.getMinute()));
            o.put("eventId", m.getEventId());
            o.put("kind", m.getKind());
            o.put("keywords", m.getKeywords());
            List<String> subjectNames = new ArrayList<>();
            for (String sid : MemoryMetadataService.parseSubjectIds(m.getSubjectIds())) {
                subjectNames.add(names.getOrDefault(sid, sid));
            }
            o.put("subjects", subjectNames);
            out.add(o);
        }
        return out;
    }
}
