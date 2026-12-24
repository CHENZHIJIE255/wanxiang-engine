package com.wanxiang.engine.service.context;

import com.wanxiang.engine.domain.state.SaveState;
import com.wanxiang.engine.service.store.SaveStateStore;
import com.wanxiang.engine.service.knowledge.KnowledgeBase;
import com.wanxiang.engine.service.state.SaveStateData;
import com.wanxiang.engine.service.turn.TurnPipeline;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.Map;

/** 调试查询：知识库文档预览与上下文构建结果预览。 */
@Service
@RequiredArgsConstructor
public class DebugQueryService {

    private final SaveStateStore saveStateStore;
    private final ContextBuilder contextBuilder;
    private final KnowledgeBase knowledgeBase;

    public Map<String, Object> debugDoc(String id) {
        String doc = knowledgeBase.docContent(id);
        return Map.of("id", id, "found", doc != null, "length", doc == null ? 0 : doc.length(),
                "content", doc == null ? "" : doc.substring(0, Math.min(1200, doc.length())));
    }

    public Map<String, Object> debugPrompts(String narration) throws Exception {
        SaveState st = saveStateStore.find(TurnPipeline.SLOT).orElseThrow(() -> new IllegalStateException("没有存档"));
        String last = narration != null ? narration : SaveStateData.of(st).lastSceneOr("（等待本回合叙事）");
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("gm", contextBuilder.build(st, "（预览输入）"));
        m.put("state", contextBuilder.buildStateInput(st, last, "（预览输入）"));
        return m;
    }
}
