package com.wanxiang.engine.editor.tools;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.wanxiang.engine.editor.draft.DraftService;
import com.wanxiang.engine.editor.protocol.ToolOutcome;
import com.wanxiang.engine.handbook.EngineHandbook;
import com.wanxiang.engine.scenario.ValidationResult;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/** 编辑器 Agent 工具执行分发：按读取/写入/校验/会话/联网分类委派给对应 handler。 */
@Slf4j
@Component
public final class EditorToolDispatcher {

    private static final Set<String> VALIDATED_WRITE_TOOLS = Set.of(
            "write_file", "write_files", "patch_file", "patch_json", "patch_files",
            "rename_file", "delete_file", "delete_files", "revert_file");

    private final DraftService draftService;
    private final ObjectMapper om;
    private final EditorReadToolHandler readHandler;
    private final EditorWriteToolHandler writeHandler;
    private final EditorValidateToolHandler validateHandler;
    private final EditorSessionToolHandler sessionHandler;
    private final EditorWebToolHandler webHandler;
    private final EditorHandbookToolHandler handbookHandler;

    public EditorToolDispatcher(DraftService draftService, ObjectMapper om, EditorWebSearchService webSearchService) {
        this.draftService = draftService;
        this.om = om;
        this.readHandler = new EditorReadToolHandler(draftService, om);
        this.writeHandler = new EditorWriteToolHandler(draftService, om);
        this.validateHandler = new EditorValidateToolHandler(draftService, om, EngineHandbook.getInstance());
        this.sessionHandler = new EditorSessionToolHandler(om);
        this.webHandler = new EditorWebToolHandler(webSearchService);
        this.handbookHandler = new EditorHandbookToolHandler(draftService, EngineHandbook.getInstance());
    }

    public ToolOutcome execute(String draftId, String toolName, Map<String, Object> args, boolean webEnabled, String webUrl, java.util.concurrent.ExecutorService readerExecutor) {
        String tool = toolName == null ? "" : toolName.trim();
        boolean mutating = VALIDATED_WRITE_TOOLS.contains(tool);
        int beforeErrors = -1;
        if (mutating) {
            try { beforeErrors = draftService.validate(draftId).getErrorCount(); } catch (Exception ignored) {
                log.debug("写入前校验失败，按未知错误数继续：{}（{}）", draftId, ignored.getMessage());
            }
        }
        try {
            ToolOutcome outcome = switch (tool) {
                case "engine_index" -> handbookHandler.toolEngineIndex(draftId, args);
                case "engine_search" -> handbookHandler.toolEngineSearch(draftId, args);
                case "engine_doc" -> handbookHandler.toolEngineDoc(draftId, args);
                case "describe_field" -> handbookHandler.toolDescribeField(draftId, args);
                case "list_files" -> readHandler.toolListFiles(draftId, args);
                case "search_draft" -> readHandler.toolSearchDraft(draftId, args);
                case "read_file" -> readHandler.toolReadFile(draftId, args);
                case "read_json" -> readHandler.toolReadJson(draftId, args);
                case "write_file" -> writeHandler.toolWriteFile(draftId, args);
                case "write_files" -> writeHandler.toolWriteFiles(draftId, args);
                case "patch_file" -> writeHandler.toolPatchFile(draftId, args);
                case "patch_json" -> writeHandler.toolPatchJson(draftId, args);
                case "patch_files" -> writeHandler.toolPatchFiles(draftId, args);
                case "outline" -> readHandler.toolOutline(draftId, args);
                case "draft_index" -> readHandler.toolDraftIndex(draftId, args);
                case "rename_file" -> writeHandler.toolRenameFile(draftId, args);
                case "delete_file" -> writeHandler.toolDeleteFile(draftId, args);
                case "delete_files" -> writeHandler.toolDeleteFiles(draftId, args);
                case "revert_file" -> writeHandler.toolRevertFile(draftId, args);
                case "validate_scenario" -> validateHandler.toolValidate(draftId, args);
                case "draft_diff" -> readHandler.toolDraftDiff(draftId, args);
                case "clone_character" -> writeHandler.toolCloneCharacter(draftId, args);
                case "update_plan" -> sessionHandler.toolUpdatePlan(args);
                case "ask_user" -> sessionHandler.toolAskUser(args);
                case "read_reference" -> readHandler.toolReadReference(draftId, args);
                case "web_search" -> webHandler.webSearch(args, webEnabled, webUrl);
                case "fetch_url" -> webHandler.fetchUrl(args, webEnabled, readerExecutor);
                default -> ToolOutcome.fail("UNKNOWN_TOOL",
                        "Unknown tool: \"" + tool + "\". Available: engine_index, engine_search, engine_doc, describe_field, list_files, search_draft, read_file, read_json, write_files, write_file, patch_file, patch_json, patch_files, outline, draft_index, rename_file, delete_file, delete_files, revert_file, validate_scenario, draft_diff, clone_character, update_plan, ask_user, read_reference"
                                + (webEnabled ? ", web_search, fetch_url" : "") + ".",
                        "Use one of the available tool names exactly as defined in the tool schema.");
            };
            if (mutating && outcome != null && outcome.ok && beforeErrors >= 0) {
                annotatePostWriteValidation(draftId, outcome, beforeErrors);
            }
            return outcome;
        } catch (IllegalArgumentException e) {
            return ToolOutcome.fail(e.getMessage());
        } catch (Exception e) {
            log.warn("编辑器工具执行失败（{}）：{}", tool, e.getMessage());
            return ToolOutcome.fail(e.getClass().getSimpleName() + ": " + e.getMessage());
        }
    }

    private void annotatePostWriteValidation(String draftId, ToolOutcome outcome, int beforeErrors) {
        try {
            ValidationResult after = draftService.validate(draftId);
            Map<String, Object> pv = new LinkedHashMap<>();
            pv.put("valid", after.isValid());
            pv.put("errorCount", after.getErrorCount());
            pv.put("beforeErrorCount", beforeErrors);
            boolean increased = after.getErrorCount() > beforeErrors;
            pv.put("errorsIncreased", increased);
            if (increased) {
                pv.put("note", "Validation errors increased after this write; the revision snapshot is kept. Run validate_scenario or revert the last change.");
            }
            String result = outcome.result == null ? "" : outcome.result.trim();
            if (result.startsWith("{")) {
                try {
                    JsonNode node = om.readTree(result);
                    if (node instanceof ObjectNode obj) {
                        obj.set("postValidation", om.valueToTree(pv));
                        outcome.result = EditorToolSupport.toJsonSafe(om, obj);
                        return;
                    }
                } catch (Exception ignored) {
                    log.debug("工具结果不是 JSON 对象，跳过 JSON 合并：{}", ignored.getMessage());
                }
            }
            outcome.result = result + "\n[post_write_validation] " + EditorToolSupport.toJsonSafe(om, pv);
        } catch (Exception e) {
            log.warn("写入后校验失败：{}", e.getMessage());
        }
    }

    public static boolean globMatches(String path, String glob) {
        return EditorReadToolHandler.globMatches(path, glob);
    }
}
