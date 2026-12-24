package com.wanxiang.engine.service.character;

import com.fasterxml.jackson.databind.JsonNode;
import com.wanxiang.engine.domain.actor.Actor;
import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.service.StateData;
import com.wanxiang.engine.service.knowledge.KnowledgeService;
import com.wanxiang.engine.service.knowledge.ObserverTextSanitizer;
import com.wanxiang.engine.service.prompt.PromptLabels;
import com.wanxiang.engine.service.read.ActorReader;
import com.wanxiang.engine.service.read.ActorView;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** 单个角色 Agent 的 user prompt 组装，从 CharacterViewBuilder 抽离。 */
@Service
@RequiredArgsConstructor
public class CharacterInputBuilder {

    private final ActorReader actorReader;
    private final KnowledgeService knowledgeService;
    private final ObserverTextSanitizer observerTextSanitizer;

    private String sanitizeForObserver(SaveState st, Actor observer, String text) {
        return observerTextSanitizer.sanitizeForObserver(st, observer, text);
    }

    private static String val(Map<?, ?> m, String key, String def) {
        Object v = m == null ? null : m.get(key);
        return v == null ? def : String.valueOf(v);
    }

    /** 生成单个角色 Agent 的 user prompt；只使用该角色可见的视图与公开事实 */
    public String buildInput(SaveState st, Actor actor, Map<String, Object> view, String playerInput, JsonNode facts) {
        // 对观察者使用其眼中的主角称呼：不知道真名的 NPC 只看到公开称呼/化名
        ActorView playerActor = st.getPlayerId() == null ? null : actorReader.find(st.getPlayerId()).orElse(null);
        String protagonist = playerActor == null ? "" : knowledgeService.displayNameForView(actor.getId(), playerActor);
        StringBuilder sb = new StringBuilder();
        sb.append(PromptLabels.get("character_view_builder.006"));
        sb.append(PromptLabels.get("character_view_builder.007")).append(view.get("name")).append(PromptLabels.get("character_view_builder.008")).append(view.get("actorId")).append(PromptLabels.get("character_view_builder.009"));
        sb.append(PromptLabels.get("character_view_builder.010")).append(view.get("publicName"));
        if (view.get("publicRole") != null) sb.append(PromptLabels.get("character_view_builder.011")).append(view.get("publicRole"));
        sb.append("\n");
        if (view.get("trueIdentity") != null && !String.valueOf(view.get("trueIdentity")).isBlank()) {
            sb.append(PromptLabels.get("character_view_builder.012")).append(view.get("trueIdentity")).append("\n");
        }
        appendSelfProfile(sb, view);
        appendTemplates(sb, view);
        if (view.get("agenda") instanceof Map<?, ?> ag) {
            sb.append(PromptLabels.get("character_view_builder.013"));
            sb.append(PromptLabels.get("character_view_builder.014")).append(val(ag, "title", ""))
              .append(PromptLabels.get("character_view_builder.015")).append(val(ag, "step", "0")).append("/").append(val(ag, "total", "0")).append(PromptLabels.get("character_view_builder.009"));
            if (ag.get("lastStep") != null) sb.append(PromptLabels.get("character_view_builder.016")).append(ag.get("lastStep")).append("\n");
            if (ag.get("nextStep") != null) {
                sb.append(PromptLabels.get("character_view_builder.017")).append(ag.get("nextStep"))
                  .append(PromptLabels.get("character_view_builder.018"))
                  .append(protagonist).append(PromptLabels.get("character_view_builder.019"));
            } else {
                sb.append(PromptLabels.get("character_view_builder.020"));
            }
        }
        List<?> goals = view.get("goals") instanceof List<?> gl ? gl : List.of();
        sb.append(PromptLabels.get("character_view_builder.021"));
        if (goals.isEmpty()) sb.append(PromptLabels.get("character_view_builder.022"));
        for (Object o : goals) {
            if (!(o instanceof Map<?, ?> g)) continue;
            sb.append("- [").append(g.get("id")).append("] ").append(g.get("text"));
            if (g.get("condition") != null && !String.valueOf(g.get("condition")).isBlank()) {
                sb.append(PromptLabels.get("character_view_builder.023")).append(g.get("condition")).append(PromptLabels.get("character_view_builder.024"));
            }
            if (g.get("steps") instanceof List<?> steps && !steps.isEmpty()) {
                List<String> parts = new ArrayList<>();
                for (Object x : steps) if (x != null) parts.add(String.valueOf(x));
                sb.append(PromptLabels.get("character_view_builder.025")).append(String.join(PromptLabels.get("character_view_builder.026"), parts));
            }
            sb.append("\n");
        }
        List<?> pendingProps = view.get("pendingProposals") instanceof List<?> pl ? pl : List.of();
        if (!pendingProps.isEmpty()) {
            sb.append(PromptLabels.get("character_view_builder.027"));
            for (Object o : pendingProps) {
                if (!(o instanceof Map<?, ?> p)) continue;
                sb.append("- [").append(p.get("id")).append(PromptLabels.get("character_view_builder.028"))
                        .append(proposalActorName(st, actor, p.get("fromId"), p.get("from")))
                        .append(PromptLabels.get("character_view_builder.029"))
                        .append(proposalObserverText(st, actor, p.get("topic")))
                        .append(PromptLabels.get("character_view_builder.030"))
                        .append(proposalObserverText(st, actor, p.get("argument")));
                if (p.get("offer") != null && !String.valueOf(p.get("offer")).isBlank()) {
                    sb.append(PromptLabels.get("character_view_builder.031")).append(proposalObserverText(st, actor, p.get("offer")));
                }
                if (p.get("suggestedGoal") != null && !String.valueOf(p.get("suggestedGoal")).isBlank()) {
                    sb.append(PromptLabels.get("character_view_builder.032")).append(proposalObserverText(st, actor, p.get("suggestedGoal")));
                }
                if (p.get("suggestedSteps") instanceof List<?> steps && !steps.isEmpty()) {
                    List<String> parts = new ArrayList<>();
                    for (Object x : steps) if (x != null) parts.add(proposalObserverText(st, actor, x));
                    sb.append(PromptLabels.get("character_view_builder.033")).append(String.join(PromptLabels.get("character_view_builder.026"), parts));
                }
                sb.append("\n");
            }
        }
        List<?> sentProps = trimSentProposals(view.get("sentProposals"));
        if (!sentProps.isEmpty()) {
            sb.append(PromptLabels.get("character_view_builder.116"));
            for (Object o : sentProps) {
                if (!(o instanceof Map<?, ?> p)) continue;
                String status = p.get("status") == null ? "" : String.valueOf(p.get("status"));
                sb.append("- [").append(p.get("id")).append(PromptLabels.get("character_view_builder.117"))
                        .append(proposalActorName(st, actor, p.get("toId"), p.get("to")))
                        .append(PromptLabels.get("character_view_builder.118"))
                        .append(proposalObserverText(st, actor, p.get("topic")))
                        .append(PromptLabels.get("character_view_builder.119")).append(sentProposalStatusLabel(status));
                if (p.get("offer") != null && !String.valueOf(p.get("offer")).isBlank()) {
                    sb.append(PromptLabels.get("character_view_builder.031")).append(proposalObserverText(st, actor, p.get("offer")));
                }
                if (p.get("suggestedGoal") != null && !String.valueOf(p.get("suggestedGoal")).isBlank()) {
                    sb.append(PromptLabels.get("character_view_builder.032")).append(proposalObserverText(st, actor, p.get("suggestedGoal")));
                }
                if (p.get("suggestedSteps") instanceof List<?> steps && !steps.isEmpty()) {
                    List<String> parts = new ArrayList<>();
                    for (Object x : steps) if (x != null) parts.add(proposalObserverText(st, actor, x));
                    sb.append(PromptLabels.get("character_view_builder.033")).append(String.join(PromptLabels.get("character_view_builder.026"), parts));
                }
                if (p.get("condition") != null && !String.valueOf(p.get("condition")).isBlank()) {
                    sb.append(PromptLabels.get("character_view_builder.120")).append(proposalObserverText(st, actor, p.get("condition")));
                }
                if (p.get("reason") != null && !String.valueOf(p.get("reason")).isBlank()) {
                    sb.append(PromptLabels.get("character_view_builder.121")).append(proposalObserverText(st, actor, p.get("reason")));
                }
                sb.append(PromptLabels.get("character_view_builder.122")).append(sentProposalReminder(status)).append("\n");
            }
        }
        sb.append(PromptLabels.get("character_view_builder.034"));
        List<?> selfSecrets = view.get("selfSecrets") instanceof List<?> l ? l : List.of();
        if (selfSecrets.isEmpty()) sb.append(PromptLabels.get("character_view_builder.022"));
        for (Object o : selfSecrets) {
            if (o instanceof Map<?, ?> m) {
                sb.append("- [").append(m.get("id")).append("] ").append(m.get("text"));
                if (m.get("keywords") instanceof List<?> kws && !kws.isEmpty()) {
                    sb.append(PromptLabels.get("character_view_builder.035")).append(String.join(PromptLabels.get("character_view_builder.036"), kws.stream().map(String::valueOf).toList())).append(PromptLabels.get("character_view_builder.024"));
                }
                if (m.get("knownBy") instanceof List<?> kb) {
                    List<String> names = new ArrayList<>();
                    for (Object k : kb) names.add(actorReader.find(String.valueOf(k)).map(a -> knowledgeService.displayNameForView(actor.getId(), a)).orElse(""));
                    if (!names.isEmpty()) sb.append(PromptLabels.get("character_view_builder.037")).append(String.join(PromptLabels.get("character_view_builder.036"), names));
                }
                sb.append("\n");
            }
        }
        sb.append(PromptLabels.get("character_view_builder.038"));
        List<?> kos = view.get("knownOtherSecrets") instanceof List<?> l2 ? l2 : List.of();
        if (kos.isEmpty()) sb.append(PromptLabels.get("character_view_builder.022"));
        for (Object o : kos) if (o instanceof Map<?, ?> m) {
            sb.append(PromptLabels.get("character_view_builder.039")).append(m.get("ownerKnownAs")).append(PromptLabels.get("character_view_builder.040")).append(m.get("secretId")).append(PromptLabels.get("character_view_builder.041"))
                    .append(m.get("text"));
            if (m.get("how") != null && !String.valueOf(m.get("how")).isBlank()) {
                sb.append(PromptLabels.get("character_view_builder.042")).append(m.get("how"));
                if (m.get("learnedTurn") != null && StateData.num(m.get("learnedTurn"), 0) > 0) {
                    sb.append(PromptLabels.get("character_view_builder.043")).append(m.get("learnedTurn")).append(PromptLabels.get("character_view_builder.044"));
                } else if ("knownBy".equals(String.valueOf(m.get("source"))) || "own".equals(String.valueOf(m.get("source")))) {
                    sb.append(PromptLabels.get("character_view_builder.045"));
                }
                sb.append(PromptLabels.get("character_view_builder.024"));
            }
            sb.append("\n");
        }

        List<?> privMsgs = view.get("privateMessages") instanceof List<?> pml ? pml : List.of();
        if (!privMsgs.isEmpty()) {
            sb.append(PromptLabels.get("character_view_builder.046"));
            for (Object o : privMsgs) {
                if (!(o instanceof Map<?, ?> m)) continue;
                sb.append("- [").append(m.get("id")).append(PromptLabels.get("character_view_builder.028"))
                        .append(proposalActorName(st, actor, m.get("fromId"), m.get("fromName")))
                        .append(PromptLabels.get("character_view_builder.047")).append(m.get("turn")).append(PromptLabels.get("character_view_builder.048")).append(m.get("purpose")).append(PromptLabels.get("character_view_builder.049"))
                        .append(proposalObserverText(st, actor, m.get("text")));
                if (!Boolean.TRUE.equals(m.get("expectsReply"))) sb.append(PromptLabels.get("character_view_builder.050"));
                sb.append("\n");
            }
            sb.append(PromptLabels.get("character_view_builder.051"));
        }
        List<?> sentPriv = view.get("sentPrivateMessages") instanceof List<?> spl ? spl : List.of();
        if (!sentPriv.isEmpty()) {
            sb.append(PromptLabels.get("character_view_builder.133"));
            for (Object o : sentPriv) {
                if (!(o instanceof Map<?, ?> m)) continue;
                String status = m.get("status") == null ? "" : String.valueOf(m.get("status"));
                sb.append("- [").append(m.get("id")).append(PromptLabels.get("character_view_builder.134"))
                        .append(proposalActorName(st, actor, m.get("toId"), m.get("toName")))
                        .append(PromptLabels.get("character_view_builder.047")).append(m.get("turn"))
                        .append(PromptLabels.get("character_view_builder.048")).append(sentPrivateStatusLabel(status))
                        .append(PromptLabels.get("character_view_builder.049")).append(proposalObserverText(st, actor, m.get("text"))).append("\n");
            }
        }
        List<?> claims = view.get("unverifiedClaims") instanceof List<?> cl ? cl : List.of();
        if (!claims.isEmpty()) {
            sb.append(PromptLabels.get("character_view_builder.052"));
            for (Object o : claims) {
                if (!(o instanceof Map<?, ?> c)) continue;
                sb.append("- [").append(c.get("id")).append("] ").append(c.get("claimantName"))
                        .append(PromptLabels.get("character_view_builder.008")).append(c.get("claimantId")).append(PromptLabels.get("character_view_builder.053"))
                        .append(c.get("targetOwnerName")).append(PromptLabels.get("character_view_builder.029")).append(c.get("claimText"))
                        .append(PromptLabels.get("character_view_builder.035")).append(c.get("keyword"))
                        .append(PromptLabels.get("character_view_builder.054"))
                        .append(val(c, "trustLevel", "unknown")).append(PromptLabels.get("character_view_builder.055"))
                        .append(val(c, "claimantAttitude", "unknown")).append(PromptLabels.get("character_view_builder.024"));
                if (Boolean.TRUE.equals(c.get("isTarget"))) sb.append(PromptLabels.get("character_view_builder.056"));
                sb.append("\n");
            }
            sb.append(PromptLabels.get("character_view_builder.057"));
        }
        sb.append(PromptLabels.get("character_view_builder.058"));
        appendList(sb, PromptLabels.get("character_view_builder.059"), view.get("beliefs"));
        appendList(sb, PromptLabels.get("character_view_builder.060"), view.get("orgKnowledge"));

        sb.append(PromptLabels.get("character_view_builder.061"));
        if (view.get("impressions") instanceof Map<?, ?> imps) {
            if (imps.isEmpty()) sb.append(PromptLabels.get("character_view_builder.022"));
            for (Object o : imps.values()) {
                if (!(o instanceof Map<?, ?> m)) continue;
                sb.append("- ").append(m.get("knownAs")).append(PromptLabels.get("character_view_builder.008")).append(m.get("subjectId")).append(PromptLabels.get("character_view_builder.062"))
                        .append(m.get("attitude")).append(PromptLabels.get("character_view_builder.063")).append(m.get("knowsIdentity") != null && Boolean.TRUE.equals(m.get("knowsIdentity")) ? PromptLabels.get("character_view_builder.064") : PromptLabels.get("character_view_builder.065"));
                if (m.get("summary") != null && !String.valueOf(m.get("summary")).isBlank()) sb.append(PromptLabels.get("character_view_builder.066")).append(m.get("summary"));
                if (m.get("keyEvents") instanceof List<?> kes && !kes.isEmpty()) {
                    sb.append(PromptLabels.get("character_view_builder.067"));
                    int start = Math.max(0, kes.size() - 3);
                    List<String> parts = new ArrayList<>();
                    for (int i = start; i < kes.size(); i++) {
                        if (kes.get(i) instanceof Map<?, ?> ke) {
                            parts.add("[" + val(ke, "type", "") + "]" + val(ke, "how", "") + "(" + val(ke, "eventId", "seed") + ")");
                        }
                    }
                    sb.append(String.join(PromptLabels.get("character_view_builder.068"), parts));
                }
                sb.append("\n");
            }
        }
        List<?> recent = view.get("recentRelations") instanceof List<?> l3 ? l3 : List.of();
        if (!recent.isEmpty()) {
            sb.append(PromptLabels.get("character_view_builder.069"));
            for (Object o : recent) if (o instanceof Map<?, ?> m) {
                sb.append(PromptLabels.get("character_view_builder.070")).append(m.get("subjectName") != null ? m.get("subjectName") : m.get("subject")).append(PromptLabels.get("character_view_builder.071"))
                        .append(val(m, "topic", "")).append(PromptLabels.get("character_view_builder.029")).append(val(m, "how", ""))
                        .append(PromptLabels.get("character_view_builder.008")).append(val(m, "confidence", "suspected")).append(PromptLabels.get("character_view_builder.009"));
            }
        }

        boolean onScene = Boolean.TRUE.equals(view.get("observerOnScene"));
        sb.append(PromptLabels.get("character_view_builder.072")).append(view.get("time"));
        if (onScene && view.get("location") != null && !String.valueOf(view.get("location")).isBlank()) {
            sb.append(PromptLabels.get("character_view_builder.063")).append(view.get("location"));
        } else if (!onScene) {
            sb.append(PromptLabels.get("character_view_builder.073")).append(protagonist).append(PromptLabels.get("character_view_builder.074"));
        }
        sb.append("\n");
        if (onScene) {
            sb.append(PromptLabels.get("character_view_builder.075"));
            List<?> vas = view.get("visibleActors") instanceof List<?> l4 ? l4 : List.of();
            if (vas.isEmpty()) sb.append(PromptLabels.get("character_view_builder.076"));
            for (Object o : vas) if (o instanceof Map<?, ?> m) {
                sb.append("- ").append(m.get("displayName")).append(PromptLabels.get("character_view_builder.008")).append(m.get("id")).append(PromptLabels.get("character_view_builder.024"));
                if (m.get("role") != null) sb.append(PromptLabels.get("character_view_builder.011")).append(m.get("role"));
                if (m.get("appearance") != null) sb.append(PromptLabels.get("character_view_builder.077")).append(m.get("appearance"));
                sb.append(PromptLabels.get("character_view_builder.078")).append(val(m, "attitude", "unknown"));
                if (m.get("impression") != null && !String.valueOf(m.get("impression")).isBlank()) sb.append(PromptLabels.get("character_view_builder.066")).append(m.get("impression"));
                sb.append("\n");
            }
        } else {
            sb.append(PromptLabels.get("character_view_builder.079")).append(protagonist).append(PromptLabels.get("character_view_builder.080"));
        }
        List<?> contacts = view.get("remoteContacts") instanceof List<?> l5 ? l5 : List.of();
        if (!contacts.isEmpty()) {
            sb.append(PromptLabels.get("character_view_builder.081"));
            for (Object o : contacts) if (o instanceof Map<?, ?> m) {
                sb.append("- ").append(m.get("displayName")).append(PromptLabels.get("character_view_builder.008")).append(m.get("id")).append(PromptLabels.get("character_view_builder.082"))
                        .append("remote".equals(String.valueOf(m.get("mode"))) ? PromptLabels.get("character_view_builder.083") : PromptLabels.get("character_view_builder.084")).append(PromptLabels.get("character_view_builder.009"));
            }
        }

        sb.append(PromptLabels.get("character_view_builder.085"));
        appendList(sb, PromptLabels.get("character_view_builder.086"), view.get("recentEvents"));
        sb.append(PromptLabels.get("character_view_builder.087"));
        appendList(sb, PromptLabels.get("character_view_builder.088"), view.get("memories"));
        List<?> subjectMemories = view.get("subjectMemories") instanceof List<?> sm ? sm : List.of();
        if (!subjectMemories.isEmpty()) {
            sb.append(PromptLabels.get("character_view_builder.139"))
                    .append(view.get("subjectMemoryName") == null ? "" : view.get("subjectMemoryName"))
                    .append(PromptLabels.get("character_view_builder.140"));
            appendList(sb, PromptLabels.get("character_view_builder.088"), subjectMemories);
        }

        if (!onScene) {
            sb.append(PromptLabels.get("character_view_builder.089")).append(protagonist)
                    .append(PromptLabels.get("character_view_builder.090"));
            return sb.toString();
        }
        boolean hearsPlayerFully = KnowledgeService.perceivesPlayerActionFully(actor, st.getPlayerId(), facts);
        sb.append(PromptLabels.get("character_view_builder.091")).append(protagonist).append(PromptLabels.get("character_view_builder.092"));
        if (hearsPlayerFully) {
            sb.append(playerInput == null ? "" : playerInput);
        } else {
            sb.append(PromptLabels.get("character_view_builder.093")).append(protagonist).append(PromptLabels.get("character_view_builder.094"));
        }
        sb.append("\n");
        sb.append(PromptLabels.get("character_view_builder.095"));
        boolean anyFact = false;
        if (facts != null && facts.isArray()) {
            for (JsonNode f : facts) {
                // 玩家也只是普通观察者：角色 Agent 只拿 perceived_by 包含自己的 fact
                if (!KnowledgeService.perceivesFact(actor, f)) continue;
                String vis = f.path("visible").asText("full");
                String actorId = f.path("actor").asText("");
                String text;
                if ("partial".equals(vis)) {
                    text = f.path("player_sees").asText("");
                    if (text.isBlank()) continue;
                    text = sanitizeForObserver(st, actor, text);
                } else {
                    // full 或 hidden：对能感知到它的 NPC 来说都是该角色知道的事实（hidden 只是玩家不知道）
                    // 事实里的 actor/name 是规范真名（如主角真名），给其他角色看时必须换成该角色眼中的称呼
                    ActorView factActor = actorId.isBlank() ? null : actorReader.find(actorId).orElse(null);
                    String shown = factActor == null ? f.path("name").asText("")
                            : knowledgeService.displayNameForView(actor.getId(), factActor);
                    text = shown + PromptLabels.get("character_view_builder.029") + f.path("did").asText("") + PromptLabels.get("character_view_builder.026") + f.path("result").asText("");
                    text = sanitizeForObserver(st, actor, text);
                }
                sb.append("- ").append(text).append("\n");
                anyFact = true;
            }
        }
        if (!anyFact) sb.append(PromptLabels.get("character_view_builder.096"));
        return sb.toString();
    }



    private static List<?> trimSentProposals(Object raw) {
        if (!(raw instanceof List<?> list)) return List.of();
        List<Object> pending = new ArrayList<>();
        List<Object> resolved = new ArrayList<>();
        for (Object o : list) {
            if (!(o instanceof Map<?, ?> m)) continue;
            if ("pending".equals(String.valueOf(m.get("status")))) pending.add(o);
            else resolved.add(o);
        }
        List<Object> out = new ArrayList<>(pending);
        int from = Math.max(0, resolved.size() - 2);
        for (int i = from; i < resolved.size(); i++) out.add(resolved.get(i));
        return out;
    }


    private void appendTemplates(StringBuilder sb, Map<String, Object> view) {
        if (!(view.get("templates") instanceof List<?> tpls) || tpls.isEmpty()) return;
        sb.append(PromptLabels.get("character_view_builder.097"));
        for (Object o : tpls) {
            if (!(o instanceof Map<?, ?> m)) continue;
            sb.append(PromptLabels.get("character_view_builder.098")).append(m.get("name")).append(PromptLabels.get("character_view_builder.008")).append(m.get("id")).append(PromptLabels.get("character_view_builder.009"));
            if (m.get("commonKnowledge") instanceof List<?> ck && !ck.isEmpty()) {
                sb.append(PromptLabels.get("character_view_builder.099")).append(String.join(PromptLabels.get("character_view_builder.068"), ck.stream().map(String::valueOf).toList())).append("\n");
            }
            if (m.get("worldview") instanceof List<?> wv && !wv.isEmpty()) {
                List<String> parts = new ArrayList<>();
                for (Object x : wv) {
                    if (x instanceof Map<?, ?> wm && wm.get("text") != null) parts.add(String.valueOf(wm.get("text")));
                    else if (x != null) parts.add(String.valueOf(x));
                }
                if (!parts.isEmpty()) sb.append(PromptLabels.get("character_view_builder.100")).append(String.join(PromptLabels.get("character_view_builder.068"), parts)).append("\n");
            }
            if (m.get("values") instanceof Map<?, ?> vals && !vals.isEmpty()) {
                List<String> parts = new ArrayList<>();
                vals.forEach((k, v) -> parts.add(k + "=" + v));
                sb.append(PromptLabels.get("character_view_builder.101")).append(String.join(PromptLabels.get("character_view_builder.082"), parts)).append("\n");
            }
            if (m.get("constraints") instanceof List<?> cs && !cs.isEmpty()) {
                sb.append(PromptLabels.get("character_view_builder.102")).append(String.join(PromptLabels.get("character_view_builder.068"), cs.stream().map(String::valueOf).toList())).append("\n");
            }
            if (m.get("speech") != null && !String.valueOf(m.get("speech")).isBlank()) {
                sb.append(PromptLabels.get("character_view_builder.103")).append(m.get("speech")).append("\n");
            }
        }
    }

    private void appendSelfProfile(StringBuilder sb, Map<String, Object> view) {
        if (view.get("gender") != null || view.get("age") != null) {
            sb.append(PromptLabels.get("character_view_builder.104")).append(view.getOrDefault("gender", "")).append(" / ").append(view.getOrDefault("age", "")).append("\n");
        }
        if (view.get("appearance") != null) sb.append(PromptLabels.get("character_view_builder.105")).append(view.get("appearance")).append("\n");
        if (view.get("cover") instanceof Map<?, ?> cover && !cover.isEmpty()) {
            sb.append(PromptLabels.get("character_view_builder.106")).append(val(cover, "name", "")).append(PromptLabels.get("character_view_builder.063")).append(val(cover, "job", "")).append("\n");
        }
        appendList(sb, PromptLabels.get("character_view_builder.107"), view.get("abilities"));
        if (view.get("items") instanceof List<?> items && !items.isEmpty()) {
            List<String> names = new ArrayList<>();
            for (Object o : items) {
                if (o instanceof Map<?, ?> m) names.add(val(m, "name", ""));
                else if (o != null) names.add(String.valueOf(o));
            }
            if (!names.isEmpty()) sb.append(PromptLabels.get("character_view_builder.108")).append(String.join(PromptLabels.get("character_view_builder.036"), names)).append("\n");
        }
        if (view.get("motives") instanceof Map<?, ?> mm) {
            if (mm.get("ultimate") instanceof Map<?, ?> u && u.get("text") != null) sb.append(PromptLabels.get("character_view_builder.109")).append(u.get("text")).append("\n");
            if (mm.get("current") instanceof Map<?, ?> c && c.get("text") != null) sb.append(PromptLabels.get("character_view_builder.110")).append(c.get("text")).append("\n");
        }
        appendList(sb, PromptLabels.get("character_view_builder.111"), view.get("constraints"));
        String persona = view.get("persona") == null ? "" : String.valueOf(view.get("persona")).trim();
        if (!persona.isBlank()) sb.append(PromptLabels.get("character_view_builder.112")).append(persona.length() > 700 ? persona.substring(0, 700) + PromptLabels.get("character_view_builder.113") : persona).append("\n");
        String examples = view.get("examples") == null ? "" : String.valueOf(view.get("examples")).trim();
        if (!examples.isBlank()) sb.append(PromptLabels.get("character_view_builder.114")).append(examples.length() > 450 ? examples.substring(0, 450) + PromptLabels.get("character_view_builder.113") : examples).append("\n");
    }


    /** 提议相关角色名按观察者视角显示（避免把未识破的真名写进 AI 上下文导致误拦） */
    private String proposalActorName(SaveState st, Actor observer, Object actorId, Object fallbackName) {
        String id = actorId == null ? "" : String.valueOf(actorId).trim();
        if (!id.isBlank()) {
            ActorView a = actorReader.find(id).orElse(null);
            if (a != null) {
                String shown = knowledgeService.displayNameForView(observer.getId(), a);
                if (shown != null && !shown.isBlank()) return sanitizeForObserver(st, observer, shown);
            }
        }
        return proposalObserverText(st, observer, fallbackName);
    }

    /** 提议正文/条件等动态文本同样按观察者清理（去掉未授权真名/秘密） */
    private String proposalObserverText(SaveState st, Actor observer, Object raw) {
        if (raw == null) return "";
        return sanitizeForObserver(st, observer, String.valueOf(raw));
    }

    private static String sentPrivateStatusLabel(String status) {
        return switch (status == null ? "" : status) {
            case "replied" -> PromptLabels.get("character_view_builder.137");
            case "expired" -> PromptLabels.get("character_view_builder.138");
            default -> PromptLabels.get("character_view_builder.136");
        };
    }

    private static String sentProposalStatusLabel(String status) {
        return switch (status == null ? "" : status) {
            case "accepted" -> PromptLabels.get("character_view_builder.124");
            case "conditional" -> PromptLabels.get("character_view_builder.125");
            case "rejected" -> PromptLabels.get("character_view_builder.126");
            case "expired" -> PromptLabels.get("character_view_builder.127");
            default -> PromptLabels.get("character_view_builder.123");
        };
    }

    private static String sentProposalReminder(String status) {
        return switch (status == null ? "" : status) {
            case "accepted" -> PromptLabels.get("character_view_builder.128");
            case "conditional" -> PromptLabels.get("character_view_builder.129");
            case "rejected" -> PromptLabels.get("character_view_builder.130");
            case "expired" -> PromptLabels.get("character_view_builder.132");
            default -> PromptLabels.get("character_view_builder.131");
        };
    }


    private void appendList(StringBuilder sb, String label, Object obj) {
        if (!(obj instanceof List<?> list) || list.isEmpty()) {
            sb.append("- ").append(label).append(PromptLabels.get("character_view_builder.115"));
            return;
        }
        for (Object o : list) if (o != null && !String.valueOf(o).isBlank()) sb.append("- ").append(label).append(PromptLabels.get("character_view_builder.029")).append(o).append("\n");
    }
}
