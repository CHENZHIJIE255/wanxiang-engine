package com.wanxiang.engine.service.knowledge;

import com.wanxiang.engine.domain.actor.Actor;
import com.wanxiang.engine.domain.shared.ActorKind;
import com.wanxiang.engine.domain.arc.ArcNode;
import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.domain.content.WorldFact;
import com.wanxiang.engine.service.store.ArcStore;
import com.wanxiang.engine.service.store.ScenarioContentStore;
import com.wanxiang.engine.service.read.ActorReader;
import com.wanxiang.engine.service.read.ActorView;
import com.wanxiang.engine.service.secret.SecretMatcher;
import com.wanxiang.engine.service.state.SaveStateData;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 观察者视角动态文本清理器：
 * 去掉未授权秘密关键词/原文、未识破角色真名（替换为公开称呼）、未解锁世界事实关键词。
 * 与 KnowledgeValidator 的硬校验共用 SecretMatcher 的归一化匹配规则。
 */
@Service
@RequiredArgsConstructor
public class ObserverTextSanitizer {

    private final KnowledgeService knowledgeService;
    private final ActorReader actorReader;
    private final ArcStore arcStore;
    private final ScenarioContentStore contentStore;

    public String sanitizeForObserver(SaveState st, Actor observer, String text) {
        if (text == null || text.isBlank() || observer == null) return text == null ? "" : text;
        String observerId = observer.getId();
        Set<String> authorized = new LinkedHashSet<>(knowledgeService.authorizedSecretIds(observerId, st));
        List<Map<String, Object>> allSecrets = knowledgeService.allSecretDescriptors();
        String allowedCorpusNorm = KnowledgeLeakPolicy.allowedCorpusNormalized(
                knowledgeService, actorReader, observerId, observer, authorized, allSecrets);
        return sanitizeCore(st, observerId, authorized, allSecrets, allowedCorpusNorm, text);
    }

    public String sanitizeForObserverView(SaveState st, ActorView observer, String text) {
        if (text == null || text.isBlank() || observer == null) return text == null ? "" : text;
        String observerId = observer.id();
        Set<String> authorized = new LinkedHashSet<>(knowledgeService.authorizedSecretIds(observerId, st));
        List<Map<String, Object>> allSecrets = knowledgeService.allSecretDescriptors();
        String allowedCorpusNorm = KnowledgeLeakPolicy.allowedCorpusNormalizedView(
                knowledgeService, actorReader, observerId, observer, authorized, allSecrets);
        return sanitizeCore(st, observerId, authorized, allSecrets, allowedCorpusNorm, text);
    }

    private String sanitizeCore(SaveState st, String observerId, Set<String> authorized,
                                List<Map<String, Object>> allSecrets, String allowedCorpusNorm, String text) {
        String out = text;
        List<String> terms = new ArrayList<>();
        for (Map<String, Object> sec : allSecrets) {
            String owner = String.valueOf(sec.get("ownerId"));
            String sid = String.valueOf(sec.get("id"));
            if (observerId.equals(owner) || authorized.contains(sid)) continue;
            for (String kw : SecretMatcher.keywordsOf(sec)) {
                if (!KnowledgeLeakPolicy.termAllowed(kw, allowedCorpusNorm)) terms.add(kw);
            }
            String stext = SecretMatcher.secretTextOf(sec);
            if (stext.length() >= 8 && !KnowledgeLeakPolicy.termAllowed(stext, allowedCorpusNorm)) terms.add(stext);
        }
        terms.sort((a, b) -> Integer.compare(b.length(), a.length()));
        for (String term : terms) if (term.length() >= 2) out = SecretMatcher.replaceTermVariants(out, term, "");

        for (ActorView other : actorReader.allIndividuals()) {
            if (other.kind() != ActorKind.INDIVIDUAL || other.id().equals(observerId)) continue;
            String trueName = String.valueOf(knowledgeService.secretInfoView(other).getOrDefault("trueName", other.name()));
            String publicName = String.valueOf(knowledgeService.publicInfoView(other).getOrDefault("publicName", other.name()));
            if (trueName.equals(publicName)) continue;
            if (!KnowledgeLeakPolicy.knowsIdentity(knowledgeService, observerId, other)) {
                out = SecretMatcher.replaceTermVariants(out, trueName, publicName);
            }
        }

        if (st != null) {
            SaveStateData data = SaveStateData.of(st);
            String arcId = data.activeArc();
            int ord = data.nodeOrd();
            List<ArcNode> nodes = arcStore.findNodesByArcIdOrderByOrdAsc(arcId);
            Set<String> passed = new HashSet<>();
            for (int i = 0; i < Math.min(ord + 1, nodes.size()); i++) passed.add(nodes.get(i).getId());
            for (WorldFact f : contentStore.findAllWorldFacts()) {
                if (f.getLockedUntil() == null || passed.contains(f.getLockedUntil())) continue;
                if (f.getKeywords() == null || f.getKeywords().isBlank()) continue;
                for (String kw : f.getKeywords().split(",")) {
                    String k = kw.trim();
                    if (k.isEmpty()) continue;
                    if (KnowledgeLeakPolicy.termAllowed(k, allowedCorpusNorm)) continue;
                    if (k.length() >= 2) out = SecretMatcher.replaceTermVariants(out, k, "");
                }
            }
        }
        return out.replaceAll("\\s{2,}", " ").trim();
    }

}
