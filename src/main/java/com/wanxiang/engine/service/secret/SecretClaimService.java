package com.wanxiang.engine.service.secret;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanxiang.engine.domain.shared.ActorKind;
import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.service.StateData;
import com.wanxiang.engine.service.knowledge.KnowledgeService;
import com.wanxiang.engine.service.prompt.PromptLabels;
import com.wanxiang.engine.service.read.ActorReader;
import com.wanxiang.engine.service.read.ActorView;
import com.wanxiang.engine.service.state.SaveStateData;
import com.wanxiang.engine.domain.secret.SecretMatcher;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 秘密指控（未经证实的 claim）：
 * - 玩家说出自己并未获授权的秘密关键词时，不视为正式暴露（不授予任何角色秘密知识），只记录为 unverified claim；
 * - 角色只能把 claim 当成“听到的指控”，可怀疑/要求证据/根据信任决定倾向，不能直接当已确认秘密；
 * - 真正获授权玩家（自己的秘密、已知秘密）说出秘密仍走 SecretExposureDetector 正式暴露；
 * - claims 随存档快照/回滚，reset 清空。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SecretClaimService {

    private static final int MAX_STORED_CLAIMS = 30;
    private static final int RECENT_TURNS = 3;

    private final ObjectMapper om;
    private final ActorReader actorReader;
    private final KnowledgeService knowledgeService;
    private final SecretStateStore secretStateStore;

    public List<Map<String, Object>> detectPlayerClaims(SaveState st, String playerInput, JsonNode facts, JsonNode factRoot) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (st == null || st.getPlayerId() == null || st.getPlayerId().isBlank()) return out;
        String input = playerInput == null ? "" : playerInput;
        if (input.isBlank()) return out;
        String playerId = st.getPlayerId();
        ActorView player = actorReader.find(playerId).orElse(null);
        if (player == null) return out;
        Set<String> authorized = knowledgeService.authorizedSecretIds(playerId, st);
        List<ActorView> valid = validIndividuals(st);
        int turn = SaveStateData.of(st).turnNo() + 1;
        for (Map<String, Object> secret : knowledgeService.allSecretDescriptors()) {
            String sid = str(secret.get("id"));
            String ownerId = str(secret.get("ownerId"));
            if (sid.isBlank() || ownerId.isBlank() || "null".equals(ownerId)) continue;
            if (authorized.contains(sid)) continue; // 玩家确实知道该秘密：走正式暴露逻辑
            String hit = SecretMatcher.findHit(input, secret);
            if (hit == null) continue;
            String ownerName = actorReader.find(ownerId).map(ActorView::name).orElse(ownerId);
            List<String> heardBy = new ArrayList<>();
            for (ActorView observer : valid) {
                if (observer.id().equals(playerId)) continue;
                if (KnowledgeService.perceivesPlayerActionFullyView(observer, playerId, facts)) heardBy.add(observer.id());
            }
            Set<String> present = new LinkedHashSet<>(heardBy);
            present.add(playerId);
            Map<String, Object> claim = new LinkedHashMap<>();
            claim.put("id", "claim_" + randomSuffix());
            claim.put("turn", turn);
            claim.put("claimantId", playerId);
            claim.put("claimantName", player.name());
            claim.put("targetSecretId", sid);
            claim.put("targetOwnerId", ownerId);
            claim.put("targetOwnerName", ownerName);
            claim.put("keyword", limit(hit, 80));
            claim.put("claimText", limit(input.replaceAll("\\s+", " "), 200));
            claim.put("status", "unverified");
            claim.put("confidence", "unverified");
            claim.put("present", new ArrayList<>(present));
            claim.put("heardBy", heardBy);
            Map<String, Object> evidence = new LinkedHashMap<>();
            evidence.put("type", "testimony");
            evidence.put("source", "claimant_statement");
            evidence.put("summary", limit(input.replaceAll("\\s+", " "), 120));
            evidence.put("verified", false);
            evidence.put("verifiable", false);
            claim.put("evidence", evidence);
            claim.put("authenticity", "unverified");
            out.add(claim);
            log.info(PromptLabels.get("secret_claim.001"),
                    player.name(), ownerName, sid);
        }
        return out;
    }

    /** prepare 阶段先合并到当前内存快照，供同回合角色 Agent 视图/闸门看到（不落库） */
    public void mergeClaimsInMemory(SaveState st, List<Map<String, Object>> claims) {
        if (st == null || claims == null || claims.isEmpty()) return;
        List<Map<String, Object>> list = new ArrayList<>(secretStateStore.claims(st));
        boolean changed = false;
        for (Map<String, Object> c : claims) {
            if (c == null) continue;
            String id = str(c.get("id"));
            if (id.isBlank()) continue;
            boolean exists = list.stream().anyMatch(x -> id.equals(str(x.get("id"))));
            if (!exists) {
                list.add(deepCopy(c));
                changed = true;
            }
        }
        if (changed) secretStateStore.putClaims(st, list);
    }

    /** 事务内落库 claims（只保留最近 30 条） */
    public void applyClaims(SaveState st, List<Map<String, Object>> claims) {
        if (st == null || claims == null || claims.isEmpty()) return;
        List<Map<String, Object>> list = new ArrayList<>(secretStateStore.claims(st));
        boolean changed = false;
        for (Map<String, Object> c : claims) {
            if (c == null) continue;
            String id = str(c.get("id"));
            if (id.isBlank()) continue;
            boolean exists = list.stream().anyMatch(x -> id.equals(str(x.get("id"))));
            if (!exists) {
                list.add(deepCopy(c));
                changed = true;
            }
        }
        if (!changed) return;
        if (list.size() > MAX_STORED_CLAIMS) {
            list = new ArrayList<>(list.subList(list.size() - MAX_STORED_CLAIMS, list.size()));
        }
        secretStateStore.putClaims(st, list);
    }

    /** 某角色可见的未经证实指控（发给他的或他当回合听到的；最近若干回合，按时间取最新 5 条） */
    public List<Map<String, Object>> claimsFor(SaveState st, String actorId) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (st == null || actorId == null || actorId.isBlank()) return out;
        int current = SaveStateData.of(st).turnNo() + 1;
        List<Map<String, Object>> visible = new ArrayList<>();
        for (Map<String, Object> c : secretStateStore.claims(st)) {
            if (!"unverified".equals(str(c.get("status")))) continue;
            // TODO(claims): 可见性只应基于 heardBy（避免目标不在场时隔空获知被指控），
            // 并评估在 applyClaims 时为 heardBy 角色写入私有 Memory（kind=claim / unverified，不授予 secretKnowledgeLog）。
            if (!actorId.equals(str(c.get("targetOwnerId"))) && !contains(c.get("heardBy"), actorId)) continue;
            int turn = StateData.num(c.get("turn"), 0);
            if (turn > 0 && current - turn > RECENT_TURNS) continue;
            visible.add(c);
        }
        visible.sort(Comparator.comparingInt(c -> StateData.num(c.get("turn"), 0)));
        int from = Math.max(0, visible.size() - 5);
        for (int i = from; i < visible.size(); i++) {
            out.add(claimView(st, actorId, visible.get(i)));
        }
        return out;
    }

    private Map<String, Object> claimView(SaveState st, String observerId, Map<String, Object> c) {
        int turn = StateData.num(c.get("turn"), 0);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", c.get("id"));
        m.put("turn", turn);
        m.put("claimantId", c.get("claimantId"));
        m.put("claimantName", c.get("claimantName"));
        m.put("targetOwnerId", c.get("targetOwnerId"));
        m.put("targetOwnerName", c.get("targetOwnerName"));
        m.put("keyword", c.get("keyword"));
        m.put("claimText", c.get("claimText"));
        m.put("status", "unverified");
        m.put("confidence", "unverified");
        m.put("authenticity", "unverified");
        Map<String, Object> evidence = new LinkedHashMap<>();
        if (c.get("evidence") instanceof Map<?, ?> em) {
            for (Map.Entry<?, ?> e : em.entrySet()) evidence.put(String.valueOf(e.getKey()), e.getValue());
        } else {
            evidence.put("type", "testimony");
            evidence.put("source", "claimant_statement");
            evidence.put("summary", c.get("claimText"));
            evidence.put("verified", false);
            evidence.put("verifiable", false);
        }
        m.put("evidence", evidence);
        String claimantId = str(c.get("claimantId"));
        Map<String, Object> imp = knowledgeService.impressionFor(observerId, claimantId);
        String attitude = imp == null ? "unknown" : str(imp.getOrDefault("attitude", "unknown"));
        if (attitude.isBlank()) attitude = "unknown";
        m.put("claimantAttitude", attitude);
        m.put("trustLevel", trustLevel(attitude));
        m.put("isTarget", observerId.equals(str(c.get("targetOwnerId"))));
        return m;
    }

    /** 观察者对指控者的态度 → 粗略信任权重（只作为提示，不改变未证实性质） */
    public static String trustLevel(String attitude) {
        String a = attitude == null ? "" : attitude.trim().toLowerCase(Locale.ROOT);
        if (a.isBlank() || "unknown".equals(a)) return "unknown";
        if (a.contains("trust") || a.contains("cooperat") || a.contains("friend") || a.contains("all") || a.contains("close")
                || a.contains("loyal") || a.contains("respect") || a.contains("warm")) return "high";
        if (a.contains("hostile") || a.contains("suspicious") || a.contains("wary") || a.contains("enemy")
                || a.contains("angry") || a.contains("afraid") || a.contains("fear")) return "low";
        try {
            double n = Double.parseDouble(a);
            if (n >= 20) return "high";
            if (n <= -20) return "low";
            return "medium";
        } catch (NumberFormatException ignored) {
            return "medium";
        }
    }

    /** 某秘密是否被某个未授权指控（claimant=playerId 或任意）指控过且仍未证实；用于收紧 learned_secret 证据 */
    public boolean hasUnverifiedClaim(SaveState st, String secretId, String claimantId) {
        if (st == null || secretId == null) return false;
        for (Map<String, Object> c : secretStateStore.claims(st)) {
            if (!"unverified".equals(str(c.get("status")))) continue;
            if (!secretId.equals(str(c.get("targetSecretId")))) continue;
            if (claimantId != null && !claimantId.isBlank() && !claimantId.equals(str(c.get("claimantId")))) continue;
            return true;
        }
        return false;
    }

    /** 事实/叙事/审校上下文：未经证实指控，不得当作事实 */
    public String contextBlock(SaveState st) {
        if (st == null) return "";
        int current = SaveStateData.of(st).turnNo() + 1;
        List<Map<String, Object>> claims = new ArrayList<>();
        for (Map<String, Object> c : secretStateStore.claims(st)) {
            if (!"unverified".equals(str(c.get("status")))) continue;
            int turn = StateData.num(c.get("turn"), 0);
            if (turn > 0 && current - turn > 1) continue; // 只在最近一回合上下文提醒，避免长期污染
            claims.add(c);
        }
        if (claims.isEmpty()) return "";
        StringBuilder sb = new StringBuilder(PromptLabels.get("secret_claim.002"));
        for (Map<String, Object> c : claims) {
            sb.append("- [").append(c.get("id")).append("] ").append(c.get("claimantName")).append(PromptLabels.get("secret_claim.003"))
                    .append(c.get("targetOwnerName")).append(PromptLabels.get("secret_claim.004")).append(c.get("claimText"))
                    .append(PromptLabels.get("secret_claim.005")).append(c.get("keyword")).append(PromptLabels.get("secret_claim.006"));
        }
        return sb.toString();
    }

    // ================= 内部工具 =================

    private Map<String, Object> deepCopy(Map<String, Object> m) {
        return om.convertValue(m, om.getTypeFactory().constructMapType(LinkedHashMap.class, String.class, Object.class));
    }

    private List<ActorView> validIndividuals(SaveState st) {
        Map<String, Object> status = SaveStateData.of(st).npcStatus();
        List<ActorView> out = new ArrayList<>();
        for (ActorView a : actorReader.allIndividuals()) {
            if (a.kind() != ActorKind.INDIVIDUAL) continue;
            Object stv = status.get(a.name());
            if ("captured".equals(stv) || "dead".equals(stv) || "left".equals(stv)) continue;
            out.add(a);
        }
        return out;
    }

    private static boolean contains(Object raw, String id) {
        if (raw instanceof List<?> l) for (Object o : l) if (id.equals(String.valueOf(o))) return true;
        return false;
    }

    private static String randomSuffix() {
        String alphabet = "abcdefghijklmnopqrstuvwxyz0123456789";
        StringBuilder sb = new StringBuilder();
        java.util.concurrent.ThreadLocalRandom r = java.util.concurrent.ThreadLocalRandom.current();
        for (int i = 0; i < 8; i++) sb.append(alphabet.charAt(r.nextInt(alphabet.length())));
        return sb.toString();
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o).trim();
    }

    private static String limit(String s, int max) {
        if (s == null) return "";
        String t = s.trim();
        return t.length() > max ? t.substring(0, max) : t;
    }
}
