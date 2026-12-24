package com.wanxiang.engine.web;

import com.wanxiang.engine.entity.SaveState;
import com.wanxiang.engine.repo.SaveRepo;
import com.wanxiang.engine.service.context.ContextBuilder;
import com.wanxiang.engine.service.knowledge.KnowledgeBase;
import com.wanxiang.engine.service.turn.TurnPipeline;
import com.wanxiang.engine.service.state.SaveStateData;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/** 调试接口：默认关闭，仅当 wanxiang.debug.enabled=true 时注册，避免泄露 GM 资料/提示词 */
@RestController
@RequestMapping("/api/debug")
@RequiredArgsConstructor
@ConditionalOnProperty(name = "wanxiang.debug.enabled", havingValue = "true")
public class DebugController {

    private final SaveRepo saveRepo;
    private final ContextBuilder contextBuilder;
    private final KnowledgeBase knowledgeBase;

    @GetMapping("/doc")
    public Map<String, Object> debugDoc(@RequestParam String id) {
        String doc = knowledgeBase.docContent(id);
        return Map.of("id", id, "found", doc != null, "length", doc == null ? 0 : doc.length(),
                "content", doc == null ? "" : doc.substring(0, Math.min(1200, doc.length())));
    }

    @GetMapping("/prompts")
    public Map<String, Object> debugPrompts(@RequestParam(required = false) String narration) throws Exception {
        SaveState st = saveRepo.findById(TurnPipeline.SLOT).orElseThrow(() -> new IllegalStateException("没有存档"));
        String last = narration != null ? narration : SaveStateData.of(st).lastSceneOr("（等待本回合叙事）");
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("gm", contextBuilder.build(st, "（预览输入）"));
        m.put("state", contextBuilder.buildStateInput(st, last, "（预览输入）"));
        return m;
    }
}
