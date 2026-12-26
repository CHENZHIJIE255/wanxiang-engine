package com.wanxiang.engine.service;

import com.wanxiang.engine.domain.actor.Actor;
import com.wanxiang.engine.service.knowledge.KnowledgeService;
import com.wanxiang.engine.service.prompt.PromptLabels;
import com.wanxiang.engine.service.read.ActorView;
import com.wanxiang.engine.service.state.ActorData;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Map;

/**
 * 统一的角色显示名解析出口：所有给某个观察者看的角色称呼都必须走这里。
 * 规则：本人显示真名；已识破身份显示真名；未识破显示 knownAs，否则 publicName/publicInfo.publicName；
 * 未识破且没有公开称呼时用公开身份（role）或“陌生人”兜底，绝不回退真名。
 * impression 读取统一委托 ActorImpressionResolver（与 KnowledgeService 共用同一实现）。
 */
@Service
@RequiredArgsConstructor
public class ActorDisplayNameResolver {

    private final ActorImpressionResolver impressionResolver;

    public String publicNameOf(Actor subject) {
        if (subject == null) return "";
        return publicNameOf(subject.getName(), ActorData.of(subject));
    }

    public String publicNameOf(ActorView subject) {
        return subject == null ? "" : publicNameOf(subject.name(), subject.data());
    }

    private String publicNameOf(String name, ActorData data) {
        String explicit = explicitPublicName(data);
        return explicit.isBlank() ? (name == null ? "" : name) : explicit;
    }

    private String explicitPublicName(ActorData data) {
        Object publicInfoName = data.publicInfo().get("publicName");
        if (publicInfoName != null && !String.valueOf(publicInfoName).isBlank()) return String.valueOf(publicInfoName).trim();
        String publicName = data.publicName();
        return publicName.isBlank() ? "" : publicName.trim();
    }

    public String displayNameFor(String observerId, Actor subject) {
        if (subject == null) return "";
        if (observerId != null && observerId.equals(subject.getId())) return subject.getName();
        return resolve(observerId, subject, impressionResolver.impressionFor(observerId, subject.getId()));
    }

    public String displayNameFor(String observerId, ActorView subject) {
        if (subject == null) return "";
        if (observerId != null && observerId.equals(subject.id())) return subject.name();
        return resolve(observerId, subject, impressionResolver.impressionFor(observerId, subject.id()));
    }

    /** 使用调用方已取得的 impression 快照解析称呼（供回合级 TurnReadContext 复用缓存，避免重复查询）。 */
    public String resolve(String observerId, Actor subject, Map<String, Object> impression) {
        if (subject == null) return "";
        if (observerId != null && observerId.equals(subject.getId())) return subject.getName();
        return resolveShownName(subject.getName(), ActorData.of(subject), impression);
    }

    public String resolve(String observerId, ActorView subject, Map<String, Object> impression) {
        if (subject == null) return "";
        if (observerId != null && observerId.equals(subject.id())) return subject.name();
        return resolveShownName(subject.name(), subject.data(), impression);
    }

    private String resolveShownName(String trueName, ActorData data, Map<String, Object> impression) {
        if (impression != null) {
            if (Boolean.TRUE.equals(impression.get("knowsIdentity"))) return trueName == null ? "" : trueName;
            Object knownAs = impression.get("knownAs");
            if (knownAs != null && !String.valueOf(knownAs).isBlank()) return String.valueOf(knownAs);
        }
        String explicit = explicitPublicName(data);
        if (!explicit.isBlank()) return explicit;
        if (data.known()) return trueName == null ? "" : trueName;
        String role = data.role();
        if (!role.isBlank()) return role;
        return PromptLabels.get("fact_validator.009");
    }
}
