package com.wanxiang.engine.service.secret;

import com.wanxiang.engine.domain.state.SaveState;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class SecretStateStoreTest {

    @Test
    @SuppressWarnings("unchecked")
    void ownsSecretClaimsWithCopySemanticsAndClearsAllSecretKeysOnReset() {
        SecretStateStore store = new SecretStateStore();
        Map<String, Object> data = new LinkedHashMap<>();
        SaveState st = SaveState.builder().slot("slot1").data(data).build();

        Map<String, Object> claim = new LinkedHashMap<>();
        claim.put("id", "claim_1");
        claim.put("evidence", new LinkedHashMap<>(Map.of("verified", false)));
        store.putClaims(st, List.of(claim));

        // putClaims 与 claims 都应返回/保存副本，调用方改嵌套结构不能污染存档
        claim.put("id", "changed");
        List<Map<String, Object>> loaded = store.claims(st);
        assertEquals("claim_1", loaded.get(0).get("id"));
        ((Map<String, Object>) loaded.get(0).get("evidence")).put("verified", true);
        loaded.get(0).put("id", "changed-again");
        List<Map<String, Object>> stored = (List<Map<String, Object>>) st.getData().get(SecretStateStore.KEY_CLAIMS);
        assertEquals("claim_1", stored.get(0).get("id"));
        assertEquals(false, ((Map<String, Object>) stored.get(0).get("evidence")).get("verified"));

        // 额外 secret key 一起验证 clearAll 统一清理
        data.put("secretExposures", new ArrayList<>(List.of(Map.of("secretId", "s_1"))));
        data.put("secretKnowledgeLog", new LinkedHashMap<>(Map.of("c_1", List.of())));
        data.put("secretKnowledge", new LinkedHashMap<>(Map.of("c_1", List.of("s_1"))));
        data.put("secretLegacyMigrated", true);
        data.put("turnNo", 5);

        store.clearAll(st);
        assertFalse(st.getData().containsKey("secretExposures"));
        assertFalse(st.getData().containsKey("secretKnowledgeLog"));
        assertFalse(st.getData().containsKey("secretKnowledge"));
        assertFalse(st.getData().containsKey("secretLegacyMigrated"));
        assertFalse(st.getData().containsKey("secretClaims"));
        assertEquals(5, st.getData().get("turnNo"), "clearAll 不应清理通用存档状态");
    }
}
