package com.wanxiang.engine.service.turn;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanxiang.engine.entity.Event;
import com.wanxiang.engine.entity.SaveState;
import com.wanxiang.engine.service.state.SaveStateData;
import com.wanxiang.engine.service.store.EventStore;
import com.wanxiang.engine.service.store.SaveStateStore;
import com.wanxiang.engine.service.LlmGateway;
import com.wanxiang.engine.service.prompt.PromptLabels;
import com.wanxiang.engine.service.scenario.ScenarioPromptService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** 每 10 回合生成前情提要：LLM 调用在事务外，生成后用短事务写入 data.summary。 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TurnSummaryService {

    private final EventStore eventStore;
    private final ScenarioPromptService scenarioPromptService;
    private final LlmGateway llm;
    private final ObjectMapper om;
    private final SaveStateStore saveStateStore;
    private final PlatformTransactionManager txManager;

    public void summarizeIfNeeded(int turnNo) {
        if (turnNo <= 0 || turnNo % 10 != 0) return;
        try {
            List<Event> evs = eventStore.findAllByOrderByDayDescHourDescMinuteDesc();
            List<Event> recent = new ArrayList<>(evs.stream().limit(10).toList());
            Collections.reverse(recent);
            StringBuilder in = new StringBuilder(PromptLabels.get("turn_pipeline.058"));
            for (Event e : recent) in.append("- ").append(e.getSummary()).append("\n");
            String sys = scenarioPromptService.append("summarize", scenarioPromptService.loadPrompt("summarize.txt"));
            JsonNode j = om.readTree(llm.chat(null, turnNo, "summarize", sys, in.toString()));
            String summary = j.path("summary").asText("").trim();
            if (!summary.isBlank()) {
                String cut = summary.length() > 400 ? summary.substring(0, 400) : summary;
                new TransactionTemplate(txManager).execute(status -> {
                    SaveState st = saveStateStore.find(TurnPipeline.SLOT).orElse(null);
                    if (st != null) {
                        SaveStateData.of(st).summary(cut);
                        saveStateStore.save(st);
                    }
                    return null;
                });
                log.info(PromptLabels.get("turn_pipeline.059"), turnNo);
            }
        } catch (Exception e) {
            log.warn(PromptLabels.get("turn_pipeline.060"), e.getMessage());
        }
    }
}
