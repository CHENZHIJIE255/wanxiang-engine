package com.wanxiang.engine.service;

import com.wanxiang.engine.domain.actor.Actor;
import com.wanxiang.engine.service.character.CharacterDataSupport;
import com.wanxiang.engine.service.knowledge.KnowledgeService;
import com.wanxiang.engine.service.read.ActorReader;
import com.wanxiang.engine.service.read.ActorView;
import com.wanxiang.engine.service.state.ActorData;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 角色 relation / impression 读取的单一出口：优先读取已生成的 data.impressions，
 * 旧数据或缺失时按 data.relations 现算。KnowledgeService 与 ActorDisplayNameResolver 共用本组件，避免两套规则漂移。
 */
@Service
@RequiredArgsConstructor
public class ActorImpressionResolver {

    private final ActorReader actorReader;

    public List<Map<String, Object>> relationsOf(String actorId) {
        return relationsOf(actorId == null ? null : actorReader.find(actorId).orElse(null));
    }

    public List<Map<String, Object>> relationsOf(Actor actor) {
        return actor == null ? new ArrayList<>() : ActorData.of(actor).relations();
    }

    public List<Map<String, Object>> relationsOf(ActorView actor) {
        return actor == null ? new ArrayList<>() : actor.data().relations();
    }

    public Map<String, Object> impressionsOf(String actorId) {
        ActorView a = actorId == null ? null : actorReader.find(actorId).orElse(null);
        return impressionsOf(a);
    }

    public Map<String, Object> impressionsOf(Actor actor) {
        return actor == null ? new LinkedHashMap<>() : impressionsFrom(actor.getId(), ActorData.of(actor));
    }

    public Map<String, Object> impressionsOf(ActorView actor) {
        return actor == null ? new LinkedHashMap<>() : impressionsFrom(actor.id(), actor.data());
    }

    private Map<String, Object> impressionsFrom(String actorId, ActorData data) {
        Map<String, Object> rawImpressions = data.impressions();
        if (rawImpressions.get("impressions") instanceof Map<?, ?> im) {
            return copyImpressions(im);
        }
        Map<String, Object> built = CharacterDataSupport.buildImpressions(actorId, data.relations(), 0);
        Object raw = built.get("impressions");
        if (raw instanceof Map<?, ?> m) return copyImpressions(m);
        return new LinkedHashMap<>();
    }

    private Map<String, Object> copyImpressions(Map<?, ?> im) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (Map.Entry<?, ?> e : im.entrySet()) {
            if (e.getValue() instanceof Map<?, ?> m) {
                Map<String, Object> copy = new LinkedHashMap<>();
                for (Map.Entry<?, ?> f : m.entrySet()) copy.put(String.valueOf(f.getKey()), f.getValue());
                out.put(String.valueOf(e.getKey()), copy);
            }
        }
        return out;
    }

    public Map<String, Object> impressionFor(String observerId, String subjectId) {
        if (observerId == null || observerId.isBlank() || subjectId == null) return null;
        Object im = impressionsOf(observerId).get(subjectId);
        return im instanceof Map<?, ?> m ? new LinkedHashMap<>((Map<String, Object>) m) : null;
    }

    public Map<String, Object> impressionFor(Actor observer, String subjectId) {
        if (observer == null || subjectId == null) return null;
        Object im = impressionsOf(observer).get(subjectId);
        return im instanceof Map<?, ?> m ? new LinkedHashMap<>((Map<String, Object>) m) : null;
    }

    public Map<String, Object> impressionFor(ActorView observer, String subjectId) {
        if (observer == null || subjectId == null) return null;
        Object im = impressionsOf(observer).get(subjectId);
        return im instanceof Map<?, ?> m ? new LinkedHashMap<>((Map<String, Object>) m) : null;
    }

}
