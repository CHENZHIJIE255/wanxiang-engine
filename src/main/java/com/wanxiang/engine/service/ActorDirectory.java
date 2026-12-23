package com.wanxiang.engine.service;

import com.wanxiang.engine.entity.Actor;
import com.wanxiang.engine.entity.ActorKind;
import com.wanxiang.engine.repo.ActorRepo;
import com.wanxiang.engine.service.state.ActorData;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;

/** 角色查表：id / 名字 / 别名 → 规范角色；以及角色配置读取（如远程通讯） */
@Service
@RequiredArgsConstructor
public class ActorDirectory {

    private final ActorRepo actorRepo;

    public List<Actor> findAll() {
        return actorRepo.findAll();
    }

    /** id / 名字 / 别名 → Actor */
    public Actor find(String key) {
        if (key == null || key.isBlank()) return null;
        String v = key.trim();
        if (actorRepo.existsById(v)) return actorRepo.findById(v).orElse(null);
        Optional<Actor> byName = actorRepo.findByName(v);
        if (byName.isPresent()) return byName.get();
        List<Actor> all = actorRepo.findAll();
        for (Actor a : all) {
            if (matchesAliasOrPublicName(a, v)) return a;
        }
        // 规范名简称/前缀唯一匹配（如 "迈尔" -> "赫伯特·迈尔"）；多候选不猜，避免误合并
        if (v.length() >= 2) {
            Actor matched = null;
            for (Actor a : all) {
                if (a.getKind() != null && a.getKind() != ActorKind.INDIVIDUAL) continue;
                String name = a.getName();
                if (name == null || name.length() <= v.length()) continue;
                if (name.endsWith(v) || name.startsWith(v)) {
                    if (matched != null) return null;
                    matched = a;
                }
            }
            if (matched != null) return matched;
        }
        return null;
    }

    /** 统一委托 ActorMentionResolver 的公开称呼集合，避免各服务维护不同的别名/大小写匹配规则 */
    private boolean matchesAliasOrPublicName(Actor a, String v) {
        if (a == null || a.getData() == null) return false;
        return ActorMentionResolver.knownNames(a).contains(v.trim().toLowerCase(java.util.Locale.ROOT));
    }

    /** id / 名字 / 别名 → 规范角色名；认不出来就原样返回 */
    public String canonicalName(String raw) {
        if (raw == null || raw.isBlank()) return raw;
        Actor a = find(raw.trim());
        return a == null ? raw.trim() : a.getName();
    }

    /** id / 名字 → 角色 id；认不出来返回 null */
    public String resolveActor(String raw) {
        if (raw == null || raw.isBlank()) return null;
        Actor a = find(raw.trim());
        return a == null ? null : a.getId();
    }

    public String nameOf(String actorId) {
        return actorRepo.findById(actorId).map(Actor::getName).orElse(actorId);
    }

    /** 是否远程角色：角色卡 data.remote=true，或身份里写明“远程” */
    public boolean isRemote(Actor a) {
        return a != null && ActorData.of(a).remote();
    }
}
