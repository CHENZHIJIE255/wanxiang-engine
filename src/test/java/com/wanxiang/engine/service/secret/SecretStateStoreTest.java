package com.wanxiang.engine.service.secret;

import com.wanxiang.engine.domain.secret.SecretClaim;
import com.wanxiang.engine.domain.secret.SecretExposure;
import com.wanxiang.engine.domain.secret.SecretKnowledgeEntry;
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

        SecretClaim claim = new SecretClaim(
                "claim_1", 0, "", "", "", "", "", "", "", "unverified", "",
                List.of(), List.of(),
                new SecretClaim.Evidence("testimony", "claimant_statement", "", false, false),
                "unverified");
        store.putClaims(st, List.of(claim));

        // 类型化记录不可变；读取返回的新记录与持久化专用副本都保留原值
        List<SecretClaim> loaded = store.claims(st);
        assertEquals("claim_1", loaded.get(0).id());
        assertFalse(loaded.get(0).evidence().verified());
        List<Map<String, Object>> stored = (List<Map<String, Object>>) st.getData().get(SecretStateStore.KEY_CLAIMS);
        assertEquals("claim_1", stored.get(0).get("id"));
        assertEquals(false, ((Map<String, Object>) stored.get(0).get("evidence")).get("verified"));

        // exposure 读写保持相同 JSON 外形，并支持按 heardBy 查询授权
        SecretExposure exposure = new SecretExposure(1, 1, 8, 0, "s_1", "c_owner", "text",
                List.of("kw"), "c_revealer", "Revealer", "kw", List.of("fact"),
                List.of("c_revealer", "c_heard"), List.of("c_heard"));
        store.putMergedExposures(st, List.of(exposure));
        List<SecretExposure> loadedExposures = store.exposures(st);
        assertEquals(1, loadedExposures.size());
        assertEquals("c_heard", loadedExposures.get(0).heardBy().get(0));
        assertEquals(1, loadedExposures.get(0).turn());
        assertTrue(store.exposureHeardSecretIds(st, "c_heard", -1).contains("s_1"));
        assertFalse(store.exposureHeardSecretIds(st, "c_revealer", -1).contains("s_1"));
        assertEquals(1, ((List<Map<String, Object>>) st.getData().get(SecretStateStore.KEY_EXPOSURES)).size());

        // 知识日志同样以类型化记录读写，存档内部保持旧 JSON 结构
        SecretKnowledgeEntry knowledge = new SecretKnowledgeEntry(
                1, 1, 8, 0, "s_1", "c_owner", "exposure", List.of("fact"),
                "c_revealer", "kw", "通过事实暴露得知", null, "known");
        store.appendKnowledgeEntry(st, "c_heard", knowledge);
        List<SecretKnowledgeEntry> knowledgeLog = store.knowledgeLog(st, "c_heard");
        assertEquals(1, knowledgeLog.size());
        assertEquals("s_1", knowledgeLog.get(0).secretId());
        assertEquals("fact", knowledgeLog.get(0).sources().get(0));
        assertTrue(store.hasKnowledgeLog(st, "c_heard", "s_1"));
        assertTrue(store.logSecretIds(st, "c_heard").contains("s_1"));
        Map<String, Object> rawLog = (Map<String, Object>) st.getData().get(SecretStateStore.KEY_KNOWLEDGE_LOG);
        assertTrue(rawLog.containsKey("c_heard"));

        // 额外 secret key 一起验证 clearAll 统一清理
        data.put("secretExposures", new ArrayList<>(List.of(Map.of("secretId", "s_1"))));
        data.put("turnNo", 5);

        store.clearAll(st);
        assertFalse(st.getData().containsKey("secretExposures"));
        assertFalse(st.getData().containsKey("secretKnowledgeLog"));
        assertFalse(st.getData().containsKey("secretClaims"));
        assertEquals(5, st.getData().get("turnNo"), "clearAll 不应清理通用存档状态");
    }
}
