package com.wanxiang.engine.service;

import com.wanxiang.engine.service.read.ActorReader;
import com.wanxiang.engine.service.read.ActorView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 回合级只读上下文缓存：在一次回合/一次视图构建内复用 Actor、impression、relation 与显示名结果，
 * 减少重复 actorRepo.findById；不是全局缓存，用完即可丢弃。
 */
public final class TurnReadContext {

    private final ActorReader actorReader;
    private final ActorImpressionResolver impressionResolver;
    private final ActorDisplayNameResolver displayNameResolver;
    private final Map<String, Optional<ActorView>> actors = new HashMap<>();
    private final Map<String, Map<String, Object>> impressionsByObserver = new HashMap<>();
    private final Map<String, List<Map<String, Object>>> relationsByActor = new HashMap<>();
    private final Map<String, String> displayNames = new HashMap<>();

    public TurnReadContext(ActorReader actorReader, ActorImpressionResolver impressionResolver,
                           ActorDisplayNameResolver displayNameResolver) {
        this.actorReader = actorReader;
        this.impressionResolver = impressionResolver;
        this.displayNameResolver = displayNameResolver;
    }

    public ActorView actor(String actorId) {
        if (actorId == null || actorId.isBlank()) return null;
        return actors.computeIfAbsent(actorId, actorReader::find).orElse(null);
    }

    public List<Map<String, Object>> relationsOf(String actorId) {
        if (actorId == null) return new ArrayList<>();
        return relationsByActor.computeIfAbsent(actorId, id -> {
            ActorView a = actor(id);
            return impressionResolver.relationsOf(a);
        });
    }

    public Map<String, Object> impressionsOf(String observerId) {
        if (observerId == null) return new LinkedHashMap<>();
        return impressionsByObserver.computeIfAbsent(observerId, id -> {
            ActorView observer = actor(id);
            return impressionResolver.impressionsOf(observer);
        });
    }

    public Map<String, Object> impressionFor(String observerId, String subjectId) {
        if (observerId == null || observerId.isBlank() || subjectId == null) return null;
        Object im = impressionsOf(observerId).get(subjectId);
        return im instanceof Map<?, ?> m ? new LinkedHashMap<>((Map<String, Object>) m) : null;
    }

    public String displayNameFor(String observerId, ActorView subject) {
        if (subject == null) return "";
        String key = (observerId == null ? "" : observerId) + "|" + subject.id();
        return displayNames.computeIfAbsent(key, k ->
                displayNameResolver.resolve(observerId, subject, impressionFor(observerId, subject.id())));
    }
}
