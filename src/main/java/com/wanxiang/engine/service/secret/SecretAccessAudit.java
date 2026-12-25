package com.wanxiang.engine.service.secret;

import com.wanxiang.engine.domain.actor.Actor;
import com.wanxiang.engine.domain.secret.SecretAccessEntry;
import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.service.state.SaveStateData;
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

    /** 仅采集记录，不写文件；TurnPipeline 在 apply 成功后调用 recordEntries 统一落盘。 */
    public SecretAccessEntry capturePromptAccess(SaveState st, Actor actor, Map<String, Object> view) {
        if (st == null || actor == null || view == null) return null;
        List<String> secretIds = new ArrayList<>();
        Object self = view.get("selfSecrets");
        if (self instanceof List<?> sl) {
            for (Object o : sl) if (o instanceof Map<?, ?> m && m.get("id") != null) secretIds.add(String.valueOf(m.get("id")));
        }
        Object other = view.get("knownOtherSecrets");
        if (other instanceof List<?> ol) {
            for (Object o : ol) if (o instanceof Map<?, ?> m && m.get("secretId") != null) secretIds.add(String.valueOf(m.get("secretId")));
        }
        log.info("秘密访问审计：{}（{}）读取 {}", actor.getName(), actor.getId(), secretIds);
        return new SecretAccessEntry(SaveStateData.of(st).turnNo() + 1, st.getDay(), st.getHour(), st.getMinute(),
                actor.getId(), actor.getName(), secretIds, "character_agent_prompt");
    }

    public void recordEntries(List<SecretAccessEntry> entries) {
        if (entries == null) return;
        for (SecretAccessEntry entry : entries) {
            if (entry != null) fileWriter.appendAccessLog(entry);
        }
    }
}
