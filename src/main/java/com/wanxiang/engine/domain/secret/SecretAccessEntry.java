package com.wanxiang.engine.domain.secret;

import java.util.List;

/** 角色 Agent 准备阶段实际读取秘密的审计记录；回合成功提交后统一落盘。 */
public record SecretAccessEntry(int turn, int day, int hour, int minute, String actorId, String actorName,
                                List<String> secretIds, String context) {
    public SecretAccessEntry {
        secretIds = secretIds == null ? List.of() : List.copyOf(secretIds);
    }
}
