package com.wanxiang.engine.service.secret;

import com.wanxiang.engine.domain.actor.Actor;
import com.wanxiang.engine.domain.state.SaveState;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** 角色 Agent 秘密访问审计：提取该角色实际拿到的秘密 id 并交给文件写入器记录 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SecretAccessAudit {

    private final SecretRuntimeFileWriter fileWriter;

    public void recordPromptAccess(SaveState st, Actor actor, Map<String, Object> view) {
        if (actor == null || view == null) return;
        List<String> secretIds = new ArrayList<>();
        Object self = view.get("selfSecrets");
        if (self instanceof List<?> sl) {
            for (Object o : sl) if (o instanceof Map<?, ?> m && m.get("id") != null) secretIds.add(String.valueOf(m.get("id")));
        }
        Object other = view.get("knownOtherSecrets");
        if (other instanceof List<?> ol) {
            for (Object o : ol) if (o instanceof Map<?, ?> m && m.get("secretId") != null) secretIds.add(String.valueOf(m.get("secretId")));
        }
        fileWriter.appendAccessLog(st, actor, secretIds);
        log.info("秘密访问审计：{}（{}）读取 {}", actor.getName(), actor.getId(), secretIds);
    }
}
