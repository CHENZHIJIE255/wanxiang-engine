package com.wanxiang.engine.service;

import com.wanxiang.engine.service.prompt.PromptComposer;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 提示词组织回归：共享片段可解析、审校规则编号连续、输出说明在最后、中英结构对齐、
 * 以及组装后的提示词快照（改 prompt 时需同步更新 src/test/resources/prompt-snapshots/）。
 */
class PromptOrganizationTest {

    private static final List<String> ROLES = List.of(
            "facts.txt", "narrative.txt", "character_agent.txt", "review_knowledge.txt", "review_narrative.txt",
            "state.txt", "summarize.txt", "combat_memory.txt", "combat_action.txt");

    private static final List<String> REVIEW_ROLES = List.of("review_knowledge.txt", "review_narrative.txt");

    private static final Pattern RULE_LINE = Pattern.compile("^R(\\d+)\\s");

    @Test
    void zhAndEnPromptsComposeCleanlyWithContinuousReviewRulesAndTrailingOutput() {
        for (String lang : List.of("zh", "en")) {
            java.util.Map<String, List<Integer>> reviewRules = new java.util.LinkedHashMap<>();
            java.util.Set<Integer> allReviewRules = new java.util.TreeSet<>();
            for (String role : ROLES) {
                String path = "prompts/" + ("en".equals(lang) ? "en/" : "") + role;
                String prompt = PromptComposer.composeResource(path);
                assertFalse(prompt.isBlank(), path);
                assertFalse(prompt.contains("{{include:"), path + " has unresolved include");
                if (REVIEW_ROLES.contains(role)) {
                    List<Integer> nums = new ArrayList<>();
                    for (String line : prompt.split("\n")) {
                        Matcher m = RULE_LINE.matcher(line);
                        if (m.find()) nums.add(Integer.parseInt(m.group(1)));
                    }
                    assertFalse(nums.isEmpty(), path + " should contain review rules");
                    reviewRules.put(role, nums);
                    for (int n : nums) {
                        assertTrue(allReviewRules.add(n), path + " duplicate review rule R" + n);
                    }
                    int lastRulePos = -1;
                    for (String line : prompt.split("\n")) {
                        if (RULE_LINE.matcher(line).find()) lastRulePos = prompt.indexOf(line);
                    }
                    int outPos = Math.max(prompt.lastIndexOf("只输出 JSON"), prompt.lastIndexOf("Output JSON only"));
                    assertTrue(outPos > lastRulePos, path + " output instruction must come after all rules");
                }
                if ("review_knowledge.txt".equals(role)) {
                    assertTrue(prompt.contains("facts_patch") && prompt.contains("perceived_by"), path);
                }
                if ("review_narrative.txt".equals(role)) {
                    assertTrue(prompt.contains("scheduled_events"), path + " patch whitelist mentions scheduled_events");
                    assertTrue(prompt.contains("side_quests") && prompt.contains("goal_updates") && prompt.contains("pending"), path);
                }
                if ("narrative.txt".equals(role)) {
                    String out = lang.equals("zh") ? "只输出 JSON。" : "Output JSON only.";
                    assertTrue(prompt.stripTrailing().endsWith(out), path + " output instruction must be last");
                }
                if ("facts.txt".equals(role) || "state.txt".equals(role)) {
                    assertTrue(prompt.contains("\"scheduled_events\":[]"), path + " must use shared deltas JSON");
                    assertTrue(prompt.contains("\"newEvents\":[{\"summary\":\"\",\"witnessed_by\":[]}]"), path);
                }
                if ("facts.txt".equals(role)) {
                    assertTrue(prompt.contains("scheduled_events"), path);
                    assertTrue(prompt.contains("side_quests"), path);
                }
                if ("character_agent.txt".equals(role)) {
                    for (String key : List.of("influence_proposals", "goal_updates", "private_messages", "combat_initiations")) {
                        assertTrue(prompt.contains(key), path + " missing " + key);
                    }
                }
            }
            List<Integer> sorted = new ArrayList<>(allReviewRules);
            assertEquals(18, sorted.size(), lang + " review rule count across atomic reviewers");
            for (int i = 0; i < sorted.size(); i++) {
                assertEquals(i + 1, sorted.get(i), lang + " review rules must be contiguous from R1 across atomic reviewers");
            }
            assertEquals(2, reviewRules.size(), lang + " should have two review groups");
        }
        // 中文/英文审校规则分组与核心字段一致
        for (String role : REVIEW_ROLES) {
            String zh = PromptComposer.composeResource("prompts/" + role);
            String en = PromptComposer.composeResource("prompts/en/" + role);
            assertEquals(reviewRuleNumbers(zh), reviewRuleNumbers(en), role + " zh/en rule parity");
        }
        String knowledgeZh = PromptComposer.composeResource("prompts/review_knowledge.txt");
        String knowledgeEn = PromptComposer.composeResource("prompts/en/review_knowledge.txt");
        for (String key : List.of("facts_patch", "perceived_by", "_agent_audit")) {
            assertTrue(knowledgeZh.contains(key), "zh knowledge review missing " + key);
            assertTrue(knowledgeEn.contains(key), "en knowledge review missing " + key);
        }
        String narrativeZh = PromptComposer.composeResource("prompts/review_narrative.txt");
        String narrativeEn = PromptComposer.composeResource("prompts/en/review_narrative.txt");
        for (String key : List.of("scheduled_events", "side_quests", "goal_updates", "pending")) {
            assertTrue(narrativeZh.contains(key), "zh narrative review missing " + key);
            assertTrue(narrativeEn.contains(key), "en narrative review missing " + key);
        }
    }

    private static List<Integer> reviewRuleNumbers(String prompt) {
        List<Integer> nums = new ArrayList<>();
        for (String line : prompt.split("\n")) {
            Matcher m = RULE_LINE.matcher(line);
            if (m.find()) nums.add(Integer.parseInt(m.group(1)));
        }
        return nums;
    }

    @Test
    void promptsStayWithinCompactBudgetsAndCoverAuditLessons() {
        java.util.Map<String, Integer> budgets = java.util.Map.ofEntries(
                java.util.Map.entry("facts.zh", 5600), java.util.Map.entry("facts.en", 11200),
                java.util.Map.entry("state.zh", 2300), java.util.Map.entry("state.en", 4100),
                java.util.Map.entry("review_knowledge.zh", 1400), java.util.Map.entry("review_knowledge.en", 2900),
                java.util.Map.entry("review_narrative.zh", 2400), java.util.Map.entry("review_narrative.en", 5100),
                java.util.Map.entry("character_agent.zh", 3100), java.util.Map.entry("character_agent.en", 6300),
                java.util.Map.entry("narrative.zh", 900), java.util.Map.entry("narrative.en", 2000),
                java.util.Map.entry("combat_memory.zh", 1200), java.util.Map.entry("combat_memory.en", 2400),
                java.util.Map.entry("combat_action.zh", 1200), java.util.Map.entry("combat_action.en", 2400));
        for (var e : budgets.entrySet()) {
            String name = e.getKey();
            String source = name.endsWith(".en") ? "prompts/en/" + name.substring(0, name.length() - 3) + ".txt"
                    : "prompts/" + name.substring(0, name.length() - 3) + ".txt";
            String prompt = PromptComposer.composeResource(source);
            assertTrue(prompt.length() <= e.getValue(), name + " exceeds compact budget: " + prompt.length() + " > " + e.getValue());
        }
        String factsZh = PromptComposer.composeResource("prompts/facts.txt");
        String factsEn = PromptComposer.composeResource("prompts/en/facts.txt");
        assertTrue(factsZh.contains("同一角色只写一次"), "facts zh should prevent duplicate character keys in notes/events");
        assertTrue(factsZh.contains("同场能听到"), "facts zh should require all present listeners in perceived_by");
        assertTrue(factsEn.contains("each character once"), "facts en should prevent duplicate character keys");
        assertTrue(factsEn.contains("Include everyone present"), "facts en should require all present listeners in perceived_by");
    }

    @Test
    void editorPromptIsCompactAndDelegatesFieldContractsToHandbook() {
        String editor = PromptComposer.composeResource("prompts/editor_agent.txt");
        assertFalse(editor.contains("{{include:"));
        for (String required : List.of("WANXIANG_EDITOR_AGENT", "STAGE GATES", "RUNTIME CONSEQUENCES",
                "VALIDATION AND SAFETY", "engine_index", "engine_search", "engine_doc", "describe_field",
                "extra", "scheduled_events", "commonKnowledge", "relations.jsonl",
                "evidenceAll", "advanceAnyKeywords", "failOutcome", "witnessedBy")) {
            assertTrue(editor.contains(required), "editor prompt missing: " + required);
        }
        String editorZh = PromptComposer.composePrompt("editor_agent", "zh-CN");
        assertFalse(editorZh.contains("{{include:"));
        assertTrue(editor.length() <= 7800, "editor en prompt too large: " + editor.length());
        assertTrue(editorZh.length() <= 4200, "editor zh prompt too large: " + editorZh.length());
        for (String required : List.of("WANXIANG_EDITOR_AGENT", "阶段门禁", "运行时后果", "校验与安全",
                "engine_index", "engine_search", "engine_doc", "describe_field", "extra",
                "scheduled_events", "commonKnowledge", "relations.jsonl", "knownBy", "failOutcome")) {
            assertTrue(editorZh.contains(required), "zh editor prompt missing: " + required);
        }
        // 详细字段契约迁到引擎百科（不再常驻提示词）
        com.wanxiang.engine.handbook.EngineHandbook handbook = com.wanxiang.engine.handbook.EngineHandbook.load();
        for (String id : List.of("fields.world.anchor.witnessedBy", "fields.world.anchor.minute",
                "fields.character.secretData.secrets", "fields.arc.endingRule.evidenceAll",
                "fields.scenario.promptExtras.character_agent", "errors.unknown_field")) {
            assertTrue(handbook.byId(id).isPresent(), "handbook missing shifted contract entry: " + id);
        }
    }

    @Test
    void assembledPromptsMatchCommittedSnapshots() throws Exception {
        String[] snapshotNames = {
                "facts.zh", "facts.en", "narrative.zh", "narrative.en", "character_agent.zh", "character_agent.en",
                "review_knowledge.zh", "review_knowledge.en", "review_narrative.zh", "review_narrative.en",
                "state.zh", "state.en", "summarize.zh", "summarize.en", "combat_memory.zh", "combat_memory.en",
                "combat_action.zh", "combat_action.en", "editor", "editor.zh"
        };
        for (String name : snapshotNames) {
            String resource = snapshotResource(name);
            String source = "editor".equals(name) ? "prompts/editor_agent.txt"
                    : "editor.zh".equals(name) ? "zh:editor_agent"
                    : name.endsWith(".en") ? "prompts/en/" + name.substring(0, name.length() - 3) + ".txt"
                    : "prompts/" + name.substring(0, name.length() - 3) + ".txt";
            String expected = readClasspath(resource);
            String actual = "zh:editor_agent".equals(source)
                    ? PromptComposer.composePrompt("editor_agent", "zh-CN")
                    : PromptComposer.composeResource(source);
            assertEquals(expected, actual, "prompt snapshot mismatch for " + name + " (source " + source
                    + "); update src/test/resources/prompt-snapshots/" + resource.substring(resource.lastIndexOf('/') + 1)
                    + " if the change is intentional");
        }
    }

    private static String snapshotResource(String name) {
        return "prompt-snapshots/" + name + ".txt";
    }

    private static String readClasspath(String path) throws Exception {
        try (InputStream in = new org.springframework.core.io.ClassPathResource(path).getInputStream()) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
