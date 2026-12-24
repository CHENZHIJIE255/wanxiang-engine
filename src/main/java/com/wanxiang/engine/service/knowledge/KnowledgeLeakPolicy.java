package com.wanxiang.engine.service.knowledge;

import com.wanxiang.engine.domain.actor.Actor;
import com.wanxiang.engine.service.read.ActorReader;
import com.wanxiang.engine.service.read.ActorView;
import com.wanxiang.engine.service.state.ActorData;
import com.wanxiang.engine.domain.secret.SecretMatcher;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 泄密检查/文本清理的白名单策略：
 * - 已授权秘密（含自己的秘密）的关键词与原文是合法上下文；
 * - 观察者自己的角色资料、公开称呼/别名、在场角色显示名与地区/派系公开名称是合法上下文；
 * - 真名是否可知以 impressions.knowsIdentity 为准，不再用“知道对方任意秘密”近似。
 */
final class KnowledgeLeakPolicy {

    private KnowledgeLeakPolicy() {}

    static String allowedCorpusNormalized(KnowledgeService knowledgeService, ActorReader actorReader,
                                         String observerId, Actor observer, Set<String> authorized,
                                         List<Map<String, Object>> allSecrets) {
        if (knowledgeService == null || observer == null) return "";
        StringBuilder raw = new StringBuilder();

        // 1) 已授权/自己的秘密关键词与原文
        if (allSecrets != null) {
            for (Map<String, Object> sec : allSecrets) {
                if (sec == null) continue;
                String sid = String.valueOf(sec.get("id"));
                String owner = String.valueOf(sec.get("ownerId"));
                if (!observerId.equals(owner) && (authorized == null || !authorized.contains(sid))) continue;
                for (String kw : SecretMatcher.keywordsOf(sec)) raw.append(kw).append('\n');
                raw.append(SecretMatcher.secretTextOf(sec)).append('\n');
            }
        }

        // 2) 观察者自己的静态角色资料（不含 relations/impressions 等动态认知，避免把待清理文本当作白名单）
        ActorData ownData = ActorData.of(observer);
        appendValue(raw, observer.getName());
        appendValue(raw, knowledgeService.publicInfo(observer));
        appendValue(raw, knowledgeService.secretInfo(observer));
        appendValue(raw, ownData.publicName());
        appendValue(raw, ownData.role());
        appendValue(raw, ownData.cardFields());
        appendValue(raw, ownData.aliases());
        if (ownData.known()) appendValue(raw, true);
        appendValue(raw, ownData.stats());
        appendValue(raw, ownData.agenda());
        appendValue(raw, ownData.persona());
        appendValue(raw, ownData.examples());

        // 3) 所有角色的公开资料/公开称呼，以及观察者已知的角色显示名；地区名称是公开地理信息；
        //    派系名称/资料可能本身就是秘密（如隐藏组织），不加入白名单
        if (actorReader != null) {
            for (ActorView a : actorReader.allIndividuals()) {
                if (a == null) continue;
                appendValue(raw, knowledgeService.publicInfoView(a));
                try { appendValue(raw, knowledgeService.displayNameForView(observerId, a)); } catch (Exception ignored) { /* best-effort 展示名 */ }
            }
            for (ActorView r : actorReader.regions()) {
                if (r != null) appendValue(raw, r.name());
            }
        }
        return SecretMatcher.normalize(raw.toString());
    }

    static String allowedCorpusNormalizedView(KnowledgeService knowledgeService, ActorReader actorReader,
                                             String observerId, ActorView observer, Set<String> authorized,
                                             List<Map<String, Object>> allSecrets) {
        if (knowledgeService == null || observer == null) return "";
        StringBuilder raw = new StringBuilder();
        if (allSecrets != null) {
            for (Map<String, Object> sec : allSecrets) {
                if (sec == null) continue;
                String sid = String.valueOf(sec.get("id"));
                String owner = String.valueOf(sec.get("ownerId"));
                if (!observerId.equals(owner) && (authorized == null || !authorized.contains(sid))) continue;
                for (String kw : SecretMatcher.keywordsOf(sec)) raw.append(kw).append('\n');
                raw.append(SecretMatcher.secretTextOf(sec)).append('\n');
            }
        }
        ActorData data = observer.data();
        appendValue(raw, observer.name());
        appendValue(raw, knowledgeService.publicInfoView(observer));
        appendValue(raw, knowledgeService.secretInfoView(observer));
        appendValue(raw, observer.publicName());
        appendValue(raw, data.role());
        appendValue(raw, data.cardFields());
        appendValue(raw, data.aliases());
        if (data.known()) appendValue(raw, true);
        appendValue(raw, data.stats());
        appendValue(raw, data.agenda());
        appendValue(raw, data.persona());
        appendValue(raw, data.examples());
        if (actorReader != null) {
            for (ActorView a : actorReader.allIndividuals()) {
                if (a == null) continue;
                appendValue(raw, knowledgeService.publicInfoView(a));
                try { appendValue(raw, knowledgeService.displayNameForView(observerId, a)); } catch (Exception ignored) { /* best-effort 展示名 */ }
            }
            for (ActorView r : actorReader.regions()) {
                if (r != null) appendValue(raw, r.name());
            }
        }
        return SecretMatcher.normalize(raw.toString());
    }

    static boolean termAllowed(String term, String allowedCorpusNormalized) {
        String n = SecretMatcher.normalize(term);
        return !n.isEmpty() && allowedCorpusNormalized != null && !allowedCorpusNormalized.isEmpty()
                && allowedCorpusNormalized.contains(n);
    }

    /** 观察者是否已识破对方真实身份（以角色主观印象投影为准）。 */
    static boolean knowsIdentity(KnowledgeService knowledgeService, String observerId, Actor other) {
        return knowsIdentity(knowledgeService, observerId, other == null ? null : other.getId());
    }

    static boolean knowsIdentity(KnowledgeService knowledgeService, String observerId, ActorView other) {
        return knowsIdentity(knowledgeService, observerId, other == null ? null : other.id());
    }

    private static boolean knowsIdentity(KnowledgeService knowledgeService, String observerId, String otherId) {
        if (knowledgeService == null || observerId == null || otherId == null) return false;
        Map<String, Object> imp = knowledgeService.impressionFor(observerId, otherId);
        return imp != null && Boolean.TRUE.equals(imp.get("knowsIdentity"));
    }

    private static void appendValue(StringBuilder sb, Object value) {
        if (value == null) return;
        if (value instanceof CharSequence cs) {
            sb.append(cs).append('\n');
        } else if (value instanceof Number || value instanceof Boolean || value instanceof Character) {
            sb.append(value).append('\n');
        } else if (value instanceof Map<?, ?> map) {
            for (Object v : map.values()) appendValue(sb, v);
        } else if (value instanceof Iterable<?> it) {
            for (Object v : it) appendValue(sb, v);
        } else if (value.getClass().isArray()) {
            int len = java.lang.reflect.Array.getLength(value);
            for (int i = 0; i < len; i++) appendValue(sb, java.lang.reflect.Array.get(value, i));
        }
    }
}
