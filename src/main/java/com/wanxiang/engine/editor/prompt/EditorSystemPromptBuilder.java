package com.wanxiang.engine.editor.prompt;

import com.wanxiang.engine.editor.draft.DraftMeta;
import com.wanxiang.engine.editor.draft.DraftService;
import com.wanxiang.engine.editor.tools.EditorToolCatalog;
import com.wanxiang.engine.service.prompt.PromptComposer;
import lombok.extern.slf4j.Slf4j;

/** 编辑器 Agent 系统提示词组装：按草稿语言与工具协议生成最终 prompt。 */
@Slf4j
public final class EditorSystemPromptBuilder {

    private EditorSystemPromptBuilder() {}

    public static String build(DraftService draftService, String draftId, boolean nativeTools, boolean webSearchEnabled) {
        DraftMeta meta = draftService.readMeta(draftId);
        boolean en = "en".equalsIgnoreCase(meta.getLanguage());
        String languageName = en ? "English (en)" : "简体中文 (zh-CN)";
        String languageCode = meta.getLanguage() == null || meta.getLanguage().isBlank() ? "zh-CN" : meta.getLanguage();
        String protocol;
        if (nativeTools) {
            protocol = en
                    ? "TOOL PROTOCOL (native tool calling):\n"
                    + "- Use the provided tools via native tool calls to inspect or modify the draft; follow each tool's JSON Schema exactly.\n"
                    + "- You may call multiple read-only tools in one turn when useful; write tools execute in the order given.\n"
                    + "- Never invent tool results, never write fake [TOOL_RESULT] blocks, and never claim validation passed without calling validate_scenario.\n"
                    + "- When the current turn or stage is complete, reply with a concise final message in plain text (no JSON wrapper)."
                    : "工具协议（原生工具调用）：\n"
                    + "- 使用原生工具调用检查或修改草稿；严格遵循每个工具的 JSON Schema。\n"
                    + "- 一轮内可调用多个只读工具；写入类工具按给定顺序执行。\n"
                    + "- 不要编造工具结果，不要伪造 [TOOL_RESULT] 块；未调用 validate_scenario 前不得声称校验通过。\n"
                    + "- 当前轮次或阶段完成时，用简洁的纯文本最终消息回复（不要 JSON 包裹）。";
        } else {
            protocol = en
                    ? "OUTPUT PROTOCOL (strict):\n"
                    + "Return exactly ONE JSON object per turn. No markdown fences, no commentary outside the JSON.\n"
                    + "To call a tool: {\"type\":\"tool\",\"tool\":\"<tool_name>\",\"args\":{...},\"thought\":\"short reason\"}\n"
                    + "To reply to the user / finish the current turn: {\"type\":\"final\",\"message\":\"...\"}\n"
                    + "Use exactly the key \"tool\" (never \"tool_name\" or \"name\"), exactly one JSON object per turn, and never append multiple objects, fake [TOOL_RESULT] blocks, or text after the JSON object."
                    : "输出协议（严格）：\n"
                    + "每轮只返回一个 JSON 对象，不要 markdown 代码围栏，JSON 外不要任何文字。\n"
                    + "调用工具：{\"type\":\"tool\",\"tool\":\"<tool_name>\",\"args\":{...},\"thought\":\"简短理由\"}\n"
                    + "回复用户/结束本轮：{\"type\":\"final\",\"message\":\"...\"}\n"
                    + "必须使用键名 \"tool\"（绝不用 \"tool_name\" 或 \"name\"），每轮只输出一个 JSON 对象，绝不追加多个对象、伪造 [TOOL_RESULT] 块或 JSON 后文字。";
        }
        String toolNames = "list_files, read_file, write_files, write_file, patch_file, delete_file, validate_scenario, update_plan, ask_user, read_reference"
                + (webSearchEnabled ? ", web_search, fetch_url" : "");
        String tools = nativeTools
                ? (en ? "TOOLS: provided through native tool definitions: " + toolNames + ". Follow each tool's JSON Schema exactly."
                : "工具：通过原生工具定义提供：" + toolNames + "。严格遵循每个工具的 JSON Schema。")
                : EditorToolCatalog.promptTools(webSearchEnabled);
        String template = loadTemplate(languageCode);
        return template
                .replace("{{language_name}}", languageName)
                .replace("{{language_code}}", languageCode)
                .replace("{{output_protocol}}", protocol)
                .replace("{{tools}}", tools);
    }

    private static String loadTemplate(String languageCode) {
        String locale = "en".equalsIgnoreCase(languageCode) ? "en" : "zh-CN";
        try {
            return PromptComposer.composePrompt("editor_agent", locale);
        } catch (Exception e) {
            log.warn("读取编辑器 Agent 系统提示词失败（{}）：{}", locale, e.getMessage());
            return "WANXIANG_EDITOR_AGENT\nYou are the scenario creation and editor agent inside Wanxiang Engine.\n"
                    + "TARGET LANGUAGE: {{language_name}}.\n"
                    + "{{output_protocol}}\n\n{{tools}}\n"
                    + "STAGE GATES: complete one stage per turn, use write_files for multiple files, validate_scenario, "
                    + "include commonKnowledge for regions/factions, never leave data.secrets empty.";
        }
    }
}
