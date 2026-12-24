package com.wanxiang.engine.service.knowledge;

import com.wanxiang.engine.domain.actor.Actor;
import com.wanxiang.engine.domain.shared.ActorKind;
import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.service.store.ActorStore;
import com.wanxiang.engine.service.read.ActorView;
import com.wanxiang.engine.service.read.DefaultActorReader;
import com.wanxiang.engine.service.store.ArcStore;
import com.wanxiang.engine.service.store.ScenarioContentStore;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class KnowledgeLeakPolicyTest {

    private Actor actor(String id, String name, String publicName, Map<String, Object> extra) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("publicName", publicName);
        data.put("publicInfo", Map.of("publicName", publicName, "role", "测试角色"));
        data.put("secretInfo", Map.of("trueName", name));
        if (extra != null) data.putAll(extra);
        return Actor.builder().id(id).name(name).kind(ActorKind.INDIVIDUAL).data(data).build();
    }

    @Test
    void allowedPublicAndAuthorizedTermsDoNotTriggerLeakBlocksButGenuineSecretsStillDo() {
        Actor observer = actor("c_obs", "观察者", "小观", Map.of("abilities", List.of("擅长账目")));
        Actor aliasActor = actor("c_alias", "隐藏别名", "公开别名X", null);
        Actor owner = actor("c_owner", "真实甲", "公开甲", null);
        Actor hidden = actor("c_hidden", "真实乙", "公开乙", null);

        Map<String, Object> authorizedSecret = new LinkedHashMap<>();
        authorizedSecret.put("id", "s_auth");
        authorizedSecret.put("ownerId", "c_owner");
        authorizedSecret.put("keywords", List.of("共词"));
        authorizedSecret.put("text", "授权文本里也会出现共词和货款这样的词");
        Map<String, Object> unauthorizedSecret = new LinkedHashMap<>();
        unauthorizedSecret.put("id", "s_other");
        unauthorizedSecret.put("ownerId", "c_owner");
        unauthorizedSecret.put("keywords", List.of("公开别名X", "共词", "账目", "独有乙"));
        unauthorizedSecret.put("text", "未授权秘密正文：独有乙");
        List<Map<String, Object>> secrets = List.of(authorizedSecret, unauthorizedSecret);

        KnowledgeService ks = mock(KnowledgeService.class);
        ActorStore repo = mock(ActorStore.class);
        ArcStore arcStore = mock(ArcStore.class);
        ScenarioContentStore contentStore = mock(ScenarioContentStore.class);
        when(repo.findByKind(ActorKind.INDIVIDUAL)).thenReturn(List.of(observer, aliasActor, owner, hidden));
        when(repo.findByKind(ActorKind.REGION)).thenReturn(List.of());
        com.wanxiang.engine.service.read.ActorReader actorReader = new DefaultActorReader(repo);
        when(ks.authorizedSecretIds(anyString(), org.mockito.ArgumentMatchers.any())).thenReturn(Set.of("s_auth"));
        when(ks.allSecretDescriptors()).thenReturn(secrets);
        when(ks.publicInfo(org.mockito.ArgumentMatchers.any())).thenAnswer(inv -> {
            Actor a = inv.getArgument(0);
            return a == null || a.getData() == null ? Map.of() : Map.of("publicName", String.valueOf(a.getData().getOrDefault("publicName", a.getName())));
        });
        when(ks.secretInfo(org.mockito.ArgumentMatchers.any())).thenAnswer(inv -> {
            Actor a = inv.getArgument(0);
            return a == null ? Map.of() : Map.of("trueName", a.getName());
        });
        when(ks.displayNameFor(anyString(), org.mockito.ArgumentMatchers.any())).thenAnswer(inv -> {
            Actor a = inv.getArgument(1);
            return a == null ? "" : String.valueOf(a.getData().getOrDefault("publicName", a.getName()));
        });
        when(ks.publicInfoView(org.mockito.ArgumentMatchers.any())).thenAnswer(inv -> {
            ActorView a = inv.getArgument(0);
            if (a == null) return Map.of();
            String pn = a.publicName();
            return Map.of("publicName", pn == null || pn.isBlank() ? a.name() : pn);
        });
        when(ks.secretInfoView(org.mockito.ArgumentMatchers.any())).thenAnswer(inv -> {
            ActorView a = inv.getArgument(0);
            return a == null ? Map.of() : Map.of("trueName", a.name());
        });
        when(ks.displayNameForView(anyString(), org.mockito.ArgumentMatchers.any())).thenAnswer(inv -> {
            ActorView a = inv.getArgument(1);
            if (a == null) return "";
            String pn = a.publicName();
            return pn == null || pn.isBlank() ? a.name() : pn;
        });
        when(ks.impressionFor(anyString(), anyString())).thenAnswer(inv -> {
            String subjectId = inv.getArgument(1);
            if ("c_owner".equals(subjectId)) return Map.of("knowsIdentity", true);
            return Map.of("knowsIdentity", false);
        });
        when(arcStore.findNodesByArcIdOrderByOrdAsc(anyString())).thenReturn(List.of());
        when(contentStore.findAllWorldFacts()).thenReturn(List.of());
        ObserverTextSanitizer sanitizer = new ObserverTextSanitizer(ks, actorReader, arcStore, contentStore);
        KnowledgeValidator validator = new KnowledgeValidator(contentStore, arcStore, actorReader, ks, sanitizer);
        SaveState st = SaveState.builder().slot("slot1").playerId("c_obs").data(new LinkedHashMap<>()).build();

        String allowedText = "公开别名X、共词、账目、公开甲都在合法上下文里";
        assertTrue(validator.checkPromptLeak(st, observer, allowedText).isEmpty(),
                "公开名称/自身资料/已授权秘密中出现的词不应触发 prompt 硬拦截");
        assertTrue(validator.checkAgentOutput(st, observer, allowedText).isEmpty(),
                "公开名称/自身资料/已授权秘密中出现的词不应触发输出硬拦截");

        assertFalse(validator.checkAgentOutput(st, observer, "我听说秘密是独有乙。").isEmpty(),
                "真正未授权的独特关键词仍应被拦截");
        assertFalse(validator.checkPromptLeak(st, observer, "关系记录：独有乙").isEmpty(),
                "真正未授权的独特关键词在 prompt 中仍应被拦截");

        assertTrue(validator.checkAgentOutput(st, observer, "真实甲来找我了。").isEmpty(),
                "已识破身份的角色真名可以正常提及");
        assertFalse(validator.checkAgentOutput(st, observer, "真实乙来找我了。").isEmpty(),
                "未识破身份的角色真名仍需拦截");

        String cleaned = sanitizer.sanitizeForObserver(st, observer, "公开别名X 共词 账目 独有乙 真实甲 真实乙");
        assertTrue(cleaned.contains("公开别名X"), "公开称呼不应被清理");
        assertTrue(cleaned.contains("共词"), "已授权秘密关键词不应被清理");
        assertTrue(cleaned.contains("账目"), "观察者自身资料词不应被清理");
        assertFalse(cleaned.contains("独有乙"), "未授权独特关键词应被清理");
        assertTrue(cleaned.contains("真实甲"), "已识破身份的真名不应被替换");
        assertFalse(cleaned.contains("真实乙"), "未识破身份的真名应被替换");
        assertTrue(cleaned.contains("公开乙"), "未识破身份的真名应替换为公开称呼");
    }
}
