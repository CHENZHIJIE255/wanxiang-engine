package com.wanxiang.engine.service.secret;

import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.service.state.SaveStateData;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 秘密授权策略（纯确定性规则，无 LLM）：
 * 授权来源 =
 *   1) 静态：自己的秘密 + secret.knownBy；
 *   2) 主数据源：secretKnowledgeLog（角色级 append-only 知识日志）；
 *   3) 同回合临时/旧存档兼容：secretExposures.heardBy；
 *   4) 旧存档/派生缓存：secretKnowledge。
 */
@Component
@RequiredArgsConstructor
public class SecretAuthorizationPolicy {

    private final SecretStateStore stateStore;

    public Set<String> authorizedSecretIds(String actorId, SaveState st, List<Map<String, Object>> allSecrets) {
        Set<String> out = new LinkedHashSet<>();
        if (actorId == null || actorId.isBlank()) return out;
        if (allSecrets != null) {
            for (Map<String, Object> s : allSecrets) {
                if (s == null) continue;
                String sid = s.get("id") == null ? "" : String.valueOf(s.get("id"));
                if (sid.isBlank()) continue;
                String ownerId = String.valueOf(s.get("ownerId"));
                if (actorId.equals(ownerId)) {
                    out.add(sid);
                    continue;
                }
                Object kb = s.get("knownBy");
                if (kb instanceof List<?> l) {
                    for (Object o : l) if (actorId.equals(String.valueOf(o))) { out.add(sid); break; }
                }
            }
        }
        if (st == null || st.getData() == null) return out;
        // 主数据源：角色级知识日志
        out.addAll(stateStore.logSecretIds(st, actorId));
        // 同回合内存快照（prepare 阶段先合并的 exposure）与旧存档兼容
        out.addAll(stateStore.exposureHeardSecretIds(st, actorId, -1));
        // 旧存档/派生缓存兼容
        out.addAll(stateStore.knowledgeCacheSecretIds(st, actorId));
        return out;
    }

    public boolean knowsSecret(String actorId, String secretId, SaveState st, List<Map<String, Object>> allSecrets) {
        return secretId != null && authorizedSecretIds(actorId, st, allSecrets).contains(secretId);
    }

    /** 本回合开始前是否已经知道某秘密（忽略 pendingTurn 当回合刚暴露的 secretExposures；用于 learned_secret 关系校验） */
    public boolean knowsSecretBeforeTurn(String actorId, String secretId, SaveState st, List<Map<String, Object>> allSecrets) {
        if (actorId == null || secretId == null) return false;
        if (allSecrets != null) {
            for (Map<String, Object> s : allSecrets) {
                if (!secretId.equals(String.valueOf(s.get("id")))) continue;
                if (actorId.equals(String.valueOf(s.get("ownerId")))) return true;
                Object kb = s.get("knownBy");
                if (kb instanceof List<?> l) for (Object o : l) if (actorId.equals(String.valueOf(o))) return true;
                break;
            }
        }
        if (st == null || st.getData() == null) return false;
        if (stateStore.logSecretIds(st, actorId).contains(secretId)) return true;
        if (stateStore.knowledgeCacheSecretIds(st, actorId).contains(secretId)) return true;
        int pendingTurn = SaveStateData.of(st).turnNo() + 1;
        return stateStore.exposureHeardSecretIds(st, actorId, pendingTurn).contains(secretId);
    }
}
