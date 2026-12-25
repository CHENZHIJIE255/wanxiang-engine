package com.wanxiang.engine.editor.prompt;

import com.wanxiang.engine.editor.draft.DraftMeta;
import com.wanxiang.engine.editor.draft.DraftService;
import com.wanxiang.engine.editor.tools.EditorToolCatalog;
import com.wanxiang.engine.i18n.ResourceMessages;
import com.wanxiang.engine.service.prompt.PromptComposer;
import lombok.extern.slf4j.Slf4j;

import java.util.Map;

/** 编辑器 Agent 系统提示词组装：按草稿语言与工具协议生成最终 prompt。 */
@Slf4j
public final class EditorSystemPromptBuilder {

    private EditorSystemPromptBuilder() {}

    public static String build(DraftService draftService, String draftId, boolean nativeTools, boolean webSearchEnabled) {
        DraftMeta meta = draftService.readMeta(draftId);
        String requestedCode = meta.getLanguage() == null || meta.getLanguage().isBlank() ? "zh-CN" : meta.getLanguage();
        String locale = "en".equalsIgnoreCase(requestedCode) ? "en" : "zh-CN";
        String languageName = ResourceMessages.get("common", locale, "language.display");
        String protocolKey = nativeTools ? "prompt.protocol.native" : "prompt.protocol.json";
        String protocol = ResourceMessages.get("editor", locale, protocolKey);
        String toolNames = "engine_index, engine_search, engine_doc, describe_field, list_files, read_file, write_files, write_file, patch_file, delete_file, validate_scenario, update_plan, ask_user, read_reference"
                + (webSearchEnabled ? ", web_search, fetch_url" : "");
        String tools = nativeTools
                ? ResourceMessages.format("editor", locale, "prompt.tools.native", Map.of("tools", toolNames))
                : EditorToolCatalog.promptTools(webSearchEnabled);
        String template = loadTemplate(requestedCode);
        return template
                .replace("{{language_name}}", languageName)
                .replace("{{language_code}}", requestedCode)
                .replace("{{output_protocol}}", protocol)
                .replace("{{tools}}", tools);
    }

    private static String loadTemplate(String languageCode) {
        String locale = "en".equalsIgnoreCase(languageCode) ? "en" : "zh-CN";
        try {
            return PromptComposer.composePrompt("editor_agent", locale);
        } catch (Exception e) {
            log.warn("读取编辑器 Agent 系统提示词失败（{}）：{}", locale, e.getMessage());
            return ResourceMessages.get("editor", locale, "prompt.fallback");
        }
    }
}
