package com.wanxiang.engine.service;

import com.wanxiang.engine.service.prompt.PromptComposer;
import com.wanxiang.engine.service.prompt.PromptLabels;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PromptComposerTest {

    @Test
    void composesNestedIncludes() {
        String facts = PromptComposer.composeResource("prompts/facts.txt");
        assertFalse(facts.contains("{{include:"));
        assertTrue(facts.contains("- 目标/提议规则："));
        assertTrue(facts.contains("- scheduled_events："));
        assertTrue(facts.contains("\"deltas\":{\"time\":\"+10m\""));
    }

    @Test
    void loadsLabelsXmlViaUnifiedJacksonLoader() {
        assertTrue(PromptLabels.size() > 500, "prompts/labels.xml should be loaded");
        assertFalse(PromptLabels.get("context_builder.001").isBlank());
        assertFalse(PromptLabels.get("scheduled_event.001").isBlank());
    }

    @Test
    void rejectsTraversalMissingAndCycles() {
        assertThrows(IllegalArgumentException.class,
                () -> PromptComposer.compose("{{include:../secret.txt}}", "test"));
        assertThrows(IllegalArgumentException.class,
                () -> PromptComposer.compose("{{include:/etc/passwd}}", "test"));
        assertThrows(IllegalStateException.class,
                () -> PromptComposer.compose("{{include:missing-file.txt}}", "test"));
        assertThrows(IllegalStateException.class,
                () -> PromptComposer.composeResource("prompts/test-cycle-a.txt"));
    }
}
