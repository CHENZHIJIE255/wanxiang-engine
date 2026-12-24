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
 * 知识权限硬校验（确定性规则，不靠模型自觉）：
 * 1) 角色 Agent 输出/生成前 prompt 不能包含未授权秘密的关键词/真名/原文，也不能包含未解锁世界事实；
 * 2) 运行时认知变化（和解/结仇/秘密学习）必须有本回合事实或发言证据支撑。
 * 文本清理委托 ObserverTextSanitizer；匹配规则统一来自 SecretMatcher。
 */
@Service
@RequiredArgsConstructor
public class KnowledgeValidator {

    private static final Set<String> STOP_BIGRAMS = Set.of(
            "我们", "你们", "他们", "她们", "它们", "这个", "那个", "因为", "所以", "然后", "但是",
            "一个", "什么", "没有", "已经", "自己", "就是", "不是", "可以", "这样", "那样");

    private final ScenarioContentStore contentStore;
    private final ArcStore arcStore;
    private final ActorReader actorReader;
    private final KnowledgeService knowledgeService;
    private final ObserverTextSanitizer observerTextSanitizer;

    /** 检查角色 Agent 的台词/动作是否越权泄密；返回违规列表（空=通过） */
    public List<String> checkAgentOutput(SaveState st, Actor observer, String text) {
        return checkAgentOutput(st, observer, text, Set.of());
    }

    /** 同上；extraAuthorized 为本回合刚通过学习/被告知/同回合临时可引用获得（尚未落库）的秘密 id */
    public List<String> checkAgentOutput(SaveState st, Actor observer, String text, Set<String> extraAuthorized) {
        return checkLeak(st, observer, text, extraAuthorized);
    }

    /** 视图入口：角色输出校验已持有 ActorView 观察者时使用 */
    public List<String> checkAgentOutputView(SaveState st, ActorView observer, String text, Set<String> extraAuthorized) {
        if (observer == null || text == null || text.isBlank()) return List.of();
        String observerId = observer.id();
        Set<String> authorized = new LinkedHashSet<>(knowledgeService.authorizedSecretIds(observerId, st));
        if (extraAuthorized != null) authorized.addAll(extraAuthorized);
        List<Map<String, Object>> allSecrets = knowledgeService.allSecretDescriptors();
        String allowedCorpusNorm = KnowledgeLeakPolicy.allowedCorpusNormalizedView(
                knowledgeService, actorReader, observerId, observer, authorized, allSecrets);
        return checkLeakText(st, observerId, text, authorized, allSecrets, allowedCorpusNorm);
    }

    /** 生成前硬拦截：模型调用前检查 system+user prompt 是否已经混入该角色无权知道的秘密/真名/未解锁事实 */
    public List<String> checkPromptLeak(SaveState st, Actor observer, String text) {
        return checkLeak(st, observer, text, Set.of());
    }

    public List<String> checkPromptLeak(SaveState st, Actor observer, String text, Set<String> extraAuthorized) {
        return checkLeak(st, observer, text, extraAuthorized);
    }

    /** 视图入口：读路径已持有 ActorView 观察者时使用 */
    public List<String> checkPromptLeakView(SaveState st, ActorView observer, String text) {
        return checkPromptLeakView(st, observer, text, Set.of());
    }

    public List<String> checkPromptLeakView(SaveState st, ActorView observer, String text, Set<String> extraAuthorized) {
        if (observer == null || text == null || text.isBlank()) return List.of();
        String observerId = observer.id();
        Set<String> authorized = new LinkedHashSet<>(knowledgeService.authorizedSecretIds(observerId, st));
        if (extraAuthorized != null) authorized.addAll(extraAuthorized);
        List<Map<String, Object>> allSecrets = knowledgeService.allSecretDescriptors();
        String allowedCorpusNorm = KnowledgeLeakPolicy.allowedCorpusNormalizedView(
                knowledgeService, actorReader, observerId, observer, authorized, allSecrets);
        return checkLeakText(st, observerId, text, authorized, allSecrets, allowedCorpusNorm);
    }

    private List<String> checkLeak(SaveState st, Actor observer, String text, Set<String> extraAuthorized) {
        if (observer == null || text == null || text.isBlank()) return List.of();
        String observerId = observer.getId();
        Set<String> authorized = new LinkedHashSet<>(knowledgeService.authorizedSecretIds(observerId, st));
        if (extraAuthorized != null) authorized.addAll(extraAuthorized);
        List<Map<String, Object>> allSecrets = knowledgeService.allSecretDescriptors();
        // 合法上下文白名单：已授权/自己的秘密、自身资料、公开称呼/别名与公开资料。
        // prompt 是引擎按角色切片拼装的，这些词出现在 prompt 里不算泄密，不能整段裸扫全拦。
        String allowedCorpusNorm = KnowledgeLeakPolicy.allowedCorpusNormalized(
                knowledgeService, actorReader, observerId, observer, authorized, allSecrets);
        return checkLeakText(st, observerId, text, authorized, allSecrets, allowedCorpusNorm);
    }

    private List<String> checkLeakText(SaveState st, String observerId, String text,
                                       Set<String> authorized, List<Map<String, Object>> allSecrets,
                                       String allowedCorpusNorm) {
        List<String> out = new ArrayList<>();
        String normalizedText = SecretMatcher.normalize(text);

        for (Map<String, Object> secret : allSecrets) {
            String sid = String.valueOf(secret.get("id"));
            String ownerId = String.valueOf(secret.get("ownerId"));
            if (observerId.equals(ownerId)) continue;
            if (authorized.contains(sid)) continue;
            for (String kw : SecretMatcher.keywordsOf(secret)) {
                if (kw.length() < 2) continue;
                if (KnowledgeLeakPolicy.termAllowed(kw, allowedCorpusNorm)) continue;
                if (SecretMatcher.containsTerm(text, normalizedText, kw)) {
                    out.add("泄露未授权秘密「" + sid + "」关键词：" + kw);
                }
            }
            String stext = SecretMatcher.secretTextOf(secret);
            if (stext.length() >= 8 && !KnowledgeLeakPolicy.termAllowed(stext, allowedCorpusNorm)
                    && SecretMatcher.containsTerm(text, normalizedText, stext)) {
                out.add("泄露未授权秘密「" + sid + "」原文");
            }
        }

        // 未识破身份的角色真名也不能说出口（以 impressions.knowsIdentity 为准，而不是“知道对方任意秘密”）
        for (ActorView other : actorReader.allIndividuals()) {
            if (other.kind() != ActorKind.INDIVIDUAL) continue;
            if (other.id().equals(observerId)) continue;
            String trueName = String.valueOf(knowledgeService.secretInfoView(other).getOrDefault("trueName", other.name()));
            String publicName = String.valueOf(knowledgeService.publicInfoView(other).getOrDefault("publicName", other.name()));
            if (trueName.isBlank() || trueName.equals(publicName)) continue;
            if (KnowledgeLeakPolicy.knowsIdentity(knowledgeService, observerId, other)) continue;
            if (SecretMatcher.containsTerm(text, normalizedText, trueName)) {
                out.add("泄露未识破角色的真名/真实称呼：" + trueName);
            }
        }

        // 未解锁世界事实关键词（GM 层秘密）；角色已通过秘密授权知道的关键词不算违规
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
                    if (SecretMatcher.containsTerm(text, normalizedText, k)) out.add("出现尚未解锁的世界事实关键词：" + k);
                }
            }
        }
        return out.stream().distinct().toList();
    }

    /** 兼容入口：委托 SecretMatcher */
    public static List<String> keywordsOf(Map<String, Object> secret) {
        return SecretMatcher.keywordsOf(secret);
    }

    /** 兼容入口：委托 SecretMatcher */
    public static String normalizedForLeakMatch(String text) {
        return SecretMatcher.normalize(text);
    }

    /** 兼容入口：委托 SecretMatcher */
    public static boolean containsTerm(String text, String normalizedText, String term) {
        return SecretMatcher.containsTerm(text, normalizedText, term);
    }

    /** 兼容入口：动态文本清理委托 ObserverTextSanitizer */
    public String sanitizeForObserver(SaveState st, Actor observer, String text) {
        return observerTextSanitizer.sanitizeForObserver(st, observer, text);
    }

    /** 关系变化/记忆 note 的“how”是否有本回合证据支撑（按中文二元组重合做确定性兜底） */
    public boolean evidenceSupports(String claim, String evidence) {
        if (claim == null || claim.isBlank() || evidence == null || evidence.isBlank()) return false;
        Set<String> claimGrams = bigrams(claim);
        if (claimGrams.isEmpty()) return false;
        String normEvidence = evidence.replaceAll("\\s+", "");
        int shared = 0;
        for (String g : claimGrams) if (normEvidence.contains(g)) shared++;
        int needed = claimGrams.size() <= 2 ? 1 : 2;
        return shared >= needed;
    }

    private Set<String> bigrams(String text) {
        Set<String> out = new LinkedHashSet<>();
        StringBuilder token = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (Character.isLetterOrDigit(c)) {
                token.append(c);
            } else {
                addBigrams(token.toString(), out);
                token.setLength(0);
            }
        }
        addBigrams(token.toString(), out);
        for (String stop : STOP_BIGRAMS) out.remove(stop);
        return out;
    }

    private void addBigrams(String token, Set<String> out) {
        if (token.length() < 2) return;
        for (int i = 0; i + 1 < token.length(); i++) {
            String g = token.substring(i, i + 2);
            if (!STOP_BIGRAMS.contains(g)) out.add(g);
        }
    }

    /** 校验 learned_secret 类认知变化：秘密存在、此前不知道、证据里确实出现该秘密的关键词/原文 */
    public List<String> checkSecretLearning(SaveState st, String observerId, String secretId, String evidence) {
        List<String> errs = new ArrayList<>();
        Map<String, Object> secret = knowledgeService.findSecret(secretId);
        if (secret == null) {
            errs.add("秘密不存在：" + secretId);
            return errs;
        }
        if (observerId.equals(String.valueOf(secret.get("ownerId")))) {
            errs.add("自己的秘密无需再学习：" + secretId);
        }
        if (knowledgeService.knowsSecretBeforeTurn(observerId, secretId, st)) {
            errs.add("角色已经知道该秘密：" + secretId);
        }
        String ev = evidence == null ? "" : evidence;
        String normEv = SecretMatcher.normalize(ev);
        boolean hit = false;
        for (String kw : SecretMatcher.keywordsOf(secret)) {
            if (kw.length() >= 2 && SecretMatcher.containsTerm(ev, normEv, kw)) { hit = true; break; }
        }
        String stext = SecretMatcher.secretTextOf(secret);
        if (!hit && stext.length() >= 6 && SecretMatcher.containsTerm(ev, normEv, stext)) hit = true;
        if (!hit) errs.add("本回合事实/发言中没有出现秘密「" + secretId + "」的内容，不能认定角色已学会");
        return errs;
    }
}
