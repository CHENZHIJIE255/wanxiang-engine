package com.wanxiang.engine.service.character;

import java.util.Set;

/** 角色 Agent 输出/关系校验共享的字段约定 */
final class CharacterAgentContract {

    private CharacterAgentContract() {}

    static final Set<String> TOPICS = Set.of(
            "about_other", "attitude", "reconcile", "conflict", "other_knows_me", "learned_secret", "correction");
    static final Set<String> CONFIDENCES = Set.of("suspected", "known");
}
