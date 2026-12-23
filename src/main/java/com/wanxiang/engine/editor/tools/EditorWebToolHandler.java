package com.wanxiang.engine.editor.tools;

import com.wanxiang.engine.editor.protocol.ToolOutcome;

import java.util.Map;
import java.util.concurrent.ExecutorService;

/** 编辑器 Agent 联网检索/抓取类工具。 */
final class EditorWebToolHandler {

    private final EditorWebSearchService webSearchService;

    EditorWebToolHandler(EditorWebSearchService webSearchService) {
        this.webSearchService = webSearchService;
    }

    ToolOutcome webSearch(Map<String, Object> args, boolean enabled, String urlTemplate) {
        return webSearchService.toolWebSearch(args, enabled, urlTemplate);
    }

    ToolOutcome fetchUrl(Map<String, Object> args, boolean enabled, ExecutorService readerExecutor) {
        return webSearchService.toolFetchUrl(args, enabled, readerExecutor);
    }
}
