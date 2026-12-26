package com.wanxiang.engine.web;

import com.wanxiang.engine.domain.combat.CombatActionRequest;
import com.wanxiang.engine.domain.combat.CombatCandidates;
import com.wanxiang.engine.domain.combat.CombatJoinProposal;
import com.wanxiang.engine.domain.combat.CombatLegalActions;
import com.wanxiang.engine.domain.combat.CombatOutcome;
import com.wanxiang.engine.domain.combat.CombatStartProposal;
import com.wanxiang.engine.domain.combat.CombatState;
import com.wanxiang.engine.service.combat.CombatLoopService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** 战斗循环 API：查询当前遭遇、发起战斗、提交行动、结束并提交故事回合。 */
@RestController
@RequestMapping("/api/combat")
@RequiredArgsConstructor
public class CombatController {

    private final CombatLoopService combatLoopService;

    @GetMapping("/state")
    public Map<String, Object> state() {
        Optional<CombatState> combat = combatLoopService.currentCombatState();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("active", combat.isPresent());
        combat.ifPresent(value -> out.put("combat", value));
        return out;
    }

    @GetMapping("/legal-actions")
    public Map<String, Object> legalActions() {
        Optional<CombatLegalActions> options = combatLoopService.legalActions();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("active", options.isPresent());
        options.ifPresent(value -> {
            out.put("actorId", value.actorId());
            out.put("actions", value.actions());
        });
        return out;
    }

    @GetMapping("/candidates")
    public CombatCandidates candidates() {
        return combatLoopService.candidates();
    }

    @PostMapping("/start")
    public CombatState start(@RequestBody(required = false) Map<String, Object> body) {
        Map<String, Object> req = body == null ? Map.of() : body;
        CombatStartProposal proposal = new CombatStartProposal(
                text(req.get("initiatorId")),
                stringList(req.get("targetIds"), "targetIds"),
                stringList(req.get("initiatorAllyIds"), "initiatorAllyIds"),
                stringList(req.get("targetAllyIds"), "targetAllyIds"),
                text(req.get("reason")));
        return combatLoopService.startCombat(proposal);
    }

    @PostMapping("/action")
    public CombatState action(@RequestBody(required = false) Map<String, Object> body) {
        Map<String, Object> req = body == null ? Map.of() : body;
        CombatActionRequest request = new CombatActionRequest(
                text(req.get("actorId")),
                text(req.get("actionId")),
                stringList(req.get("targetIds"), "targetIds"),
                text(req.get("reason")));
        return combatLoopService.submitAction(request, requiredRevision(req));
    }

    @PostMapping("/join")
    public CombatState join(@RequestBody(required = false) Map<String, Object> body) {
        Map<String, Object> req = body == null ? Map.of() : body;
        CombatJoinProposal proposal = new CombatJoinProposal(
                text(req.get("actorId")), text(req.get("side")));
        return combatLoopService.joinCombat(proposal, requiredRevision(req));
    }

    @PostMapping("/ai-action")
    public CombatState aiAction(@RequestBody(required = false) Map<String, Object> body) {
        Map<String, Object> req = body == null ? Map.of() : body;
        return combatLoopService.autoAction(requiredRevision(req));
    }

    @PostMapping("/finish")
    public CombatOutcome finish(@RequestBody(required = false) Map<String, Object> body) {
        Map<String, Object> req = body == null ? Map.of() : body;
        return combatLoopService.finishCombat(requiredRevision(req));
    }

    private static long requiredRevision(Map<String, Object> body) {
        Object raw = body.get("expectedRevision");
        if (raw instanceof Number n) return n.longValue();
        if (raw instanceof String s && !s.isBlank()) {
            try {
                return Long.parseLong(s.trim());
            } catch (NumberFormatException ignored) {
                // fall through to English error
            }
        }
        throw new IllegalArgumentException("expectedRevision is required");
    }

    private static List<String> stringList(Object raw, String field) {
        if (raw == null) return List.of();
        if (!(raw instanceof List<?> list)) throw new IllegalArgumentException(field + " must be a list");
        List<String> out = new ArrayList<>();
        for (Object item : list) {
            if (item != null && !String.valueOf(item).isBlank()) out.add(String.valueOf(item));
        }
        return out;
    }

    private static String text(Object raw) {
        return raw == null ? "" : String.valueOf(raw);
    }
}
