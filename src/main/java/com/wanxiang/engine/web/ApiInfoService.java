package com.wanxiang.engine.web;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/** 公开 API 索引：路由列表从 Spring RequestMappingHandlerMapping 实时生成，说明文案集中维护，避免与实际路由漂移。 */
@Service
public class ApiInfoService {

    private static final String UNDOCUMENTED = "（未登记说明）";
    private static final Map<String, String> DESCRIPTIONS = descriptions();

    private final ObjectProvider<RequestMappingHandlerMapping> handlerMappingProvider;

    public ApiInfoService(ObjectProvider<RequestMappingHandlerMapping> handlerMappingProvider) {
        this.handlerMappingProvider = handlerMappingProvider;
    }

    public Map<String, Object> apiInfo() {
        Map<String, String> endpoints = new LinkedHashMap<>();
        for (String key : actualRouteKeys()) {
            endpoints.put(key, DESCRIPTIONS.getOrDefault(key, UNDOCUMENTED));
        }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", "wanxiang-engine");
        m.put("description", "万象引擎（Wanxiang Engine）本地文字跑团 TRPG API（默认仅同源访问；跨域需配置 wanxiang.web.allowed-origins；技术标识 wanxiang-engine）");
        m.put("endpoints", endpoints);
        m.put("turnExample", Map.of("method", "POST", "path", "/api/turn", "body", Map.of("input", "你的行动")));
        return m;
    }

    static Set<String> documentedKeys() {
        return DESCRIPTIONS.keySet();
    }

    private Set<String> actualRouteKeys() {
        RequestMappingHandlerMapping mapping = handlerMappingProvider.getIfAvailable();
        Set<String> keys = new TreeSet<>();
        if (mapping == null) return keys;
        for (Map.Entry<RequestMappingInfo, ?> e : mapping.getHandlerMethods().entrySet()) {
            RequestMappingInfo info = e.getKey();
            Set<RequestMethod> methods = info.getMethodsCondition().getMethods();
            for (String pattern : info.getPatternValues()) {
                if (!isPublicApiPath(pattern)) continue;
                if (methods.isEmpty()) {
                    keys.add("GET " + pattern);
                } else {
                    for (RequestMethod method : methods) keys.add(method.name() + " " + pattern);
                }
            }
        }
        return keys;
    }

    private static boolean isPublicApiPath(String pattern) {
        if (pattern == null) return false;
        if (!pattern.equals("/api") && !pattern.startsWith("/api/")) return false;
        return !pattern.startsWith("/api/debug/") && !pattern.equals("/api/debug");
    }

    private static Map<String, String> descriptions() {
        Map<String, String> map = new LinkedHashMap<>();
        add(map, "GET /api/combat/state", "查看当前战斗遭遇状态（非 COMBAT 模式 active=false）");
        add(map, "GET /api/combat/candidates", "手动发起战斗的候选角色列表（玩家可见称呼/在场/可行动）");
        add(map, "POST /api/combat/start", "发起战斗：JSON body {\"initiatorId\":\"...\",\"targetIds\":[\"...\"],\"initiatorAllyIds\":[],\"targetAllyIds\":[],\"reason\":\"...\"}");
        add(map, "GET /api/combat/legal-actions", "查看当前行动者可选的合法动作与目标列表");
        add(map, "POST /api/combat/action", "提交当前战斗行动意图：JSON body {\"actorId\":\"...\",\"actionId\":\"basic_attack\",\"targetIds\":[\"...\"],\"reason\":\"可选\",\"expectedRevision\":0}");
        add(map, "POST /api/combat/join", "中途加入当前战斗：JSON body {\"actorId\":\"...\",\"side\":\"...\",\"expectedRevision\":0}");
        add(map, "POST /api/combat/ai-action", "AI 从合法动作/目标中确定性选择并提交一次行动：JSON body {\"expectedRevision\":0}");
        add(map, "POST /api/combat/finish", "结束已满足终局条件的战斗并 commit 故事回合：JSON body {\"expectedRevision\":0}");
        add(map, "POST /api/turn", "执行一回合：JSON body {\"input\":\"你的行动\"}");
        add(map, "POST /api/turn/stream", "流式执行一回合（SSE）：推送 stage 阶段进度事件与审校后的最终 result（不提前推送叙事 token）；JSON body {\"input\":\"你的行动\"}");
        add(map, "POST /api/rollback", "回滚到前 N 个回合：JSON body {\"steps\":1}（默认 1，受快照上限限制）");
        add(map, "POST /api/saves", "将当前进度另存为命名存档槽：JSON body {\"name\":\"存档名\"}");
        add(map, "POST /api/saves/{slotId}/rename", "重命名存档槽：JSON body {\"name\":\"新名称\"}");
        add(map, "POST /api/proposals", "玩家向 AI 角色发出劝说提议：JSON body {\"target\":\"角色名或id\",\"topic\":\"...\",\"argument\":\"...\",\"offer\":\"...\",\"suggestedGoal\":\"...\",\"suggestedSteps\":[\"...\"]}");
        add(map, "POST /api/proposals/{proposalId}/decision", "玩家回应角色提出的劝说提案：JSON body {\"decision\":\"accepted|conditional|rejected\",\"condition\":\"\",\"reason\":\"\"}");
        add(map, "POST /api/private-messages", "玩家主动发起私聊：JSON body {\"target\":\"角色名或id\",\"text\":\"...\"}");
        add(map, "POST /api/private-messages/{messageId}/reply", "玩家回复角色发来的私聊消息：JSON body {\"text\":\"...\"}");
            add(map, "GET /api/health", "服务健康状态");
            add(map, "GET /api/meta", "剧本元信息：名称、节点总数、地区名与地区层级（regionParents）、结局文案");
            add(map, "GET /api/state", "当前存档玩家可见状态（时钟/回合/物品/角色状态/队伍状态等）");
            add(map, "GET /api/scene", "当前场面：第 0 回合给开场场景与参考选项；之后给上一回合叙事/选项与近期对话历史（刷新/切换后恢复页面）");
            add(map, "GET /api/turn/status", "查询当前是否正在生成回合（页面刷新/重进后用于等待上一回合完成）");
            add(map, "GET /api/events", "事件日志");
            add(map, "GET /api/memories", "主角自己的记忆（不返回其他角色的私密记忆）");
            add(map, "GET /api/facts", "玩家已知事实/线索/物品/人物/威胁");
            add(map, "GET /api/impressions", "玩家视角的当前人物印象（派生只读视图，不泄露他人秘密）");
            add(map, "POST /api/reset", "重置本局");
            add(map, "GET /api/snapshots", "查看当前回合与可回滚快照信息");
            add(map, "GET /api/saves", "列出当前剧本的命名存档槽与当前进度摘要");
            add(map, "POST /api/saves/{slotId}/load", "读取指定存档槽并恢复当前运行时状态");
            add(map, "POST /api/saves/{slotId}/overwrite", "用当前进度覆盖指定存档槽");
            add(map, "GET /api/saves/{slotId}/export", "导出单个存档槽为 zip 文件");
            add(map, "POST /api/saves/import", "导入存档槽 zip 文件（multipart 字段 file）");
            add(map, "DELETE /api/saves/{slotId}", "删除指定存档槽");
            add(map, "GET /api/codex", "玩家统一图鉴：已探索地区、已知派系、物品与公开人物（只返回玩家已知内容）");
            add(map, "GET /api/codex/regions", "玩家已探索地区图鉴（只返回已到达地区及其上级地区的公开常识）");
            add(map, "GET /api/scenarios", "剧本门户：列出剧本库中的全部剧本、统计与各自存档进度");
            add(map, "GET /api/scenarios/current", "当前活动剧本信息");
            add(map, "POST /api/scenarios/{id}/open", "进入/切换剧本：保存当前进度并加载目标剧本（恢复各自存档）");
            add(map, "POST /api/scenarios/import", "导入新剧本 zip 到剧本库（multipart 字段 file，不切换当前剧本）");
            add(map, "GET /api/scenarios/{id}/export", "导出剧本库中的指定剧本为 zip");
            add(map, "DELETE /api/scenarios/{id}", "删除剧本库中的非活动剧本及其独立运行时数据（活动剧本需先切换）");
            add(map, "GET /api/scenario/export", "导出当前剧本为 zip");
            add(map, "POST /api/scenario/import", "兼容旧接口：导入剧本 zip 并替换当前剧本（会清空当前剧本存档）");
            add(map, "GET /api/player-card", "读取主角卡（开局自定义表单）");
            add(map, "POST /api/player-card", "开局第 0 回合保存自定义主角卡（运行时 override，不改静态剧本文件）");
            add(map, "GET /api/logs/errors", "查看本地错误日志（data/logs/error-YYYY-MM-DD.log）尾部");
            add(map, "GET /api/settings/llm", "API 设置/引导页：查看当前模型配置（API Key 脱敏，不返回明文）");
            add(map, "POST /api/settings/llm", "API 设置/引导页：保存模型 API Key / Base URL / Model，立即生效无需重启");
            add(map, "POST /api/settings/llm/test", "API 设置/引导页：测试当前模型连接");
            add(map, "GET /api/settings/llm/presets", "API 设置/引导页：列出内置 OpenAI 兼容提供商预设（DeepSeek/OpenAI/OpenRouter/Ollama/LM Studio 等）");
            add(map, "GET /api/editor/drafts", "编辑器：列出草稿（位于 scenarios/.drafts/，不属于剧本库）");
            add(map, "POST /api/editor/drafts", "编辑器：新建空白草稿或复制现有静态剧本（不复制存档/覆盖/秘密）");
            add(map, "POST /api/editor/drafts/{draftId}/validate", "编辑器：结构化校验（errors/warnings + path/field）");
            add(map, "POST /api/editor/drafts/{draftId}/scaffold", "编辑器：快速新建地区/派系/角色/支线（写入对应文件与 world/docs 索引）");
            add(map, "POST /api/editor/drafts/{draftId}/preview", "编辑器：依赖隔离运行时试玩草稿（要求 0 error）；POST /api/editor/preview/stop 退出");
            add(map, "POST /api/editor/drafts/{draftId}/publish", "编辑器：发布为新剧本（生成不冲突新 ID，不覆盖已有剧本/存档）");
            add(map, "GET /api/editor/drafts/{draftId}/sessions", "编辑器：AI Agent 会话列表（消息/计划/用量持久化）");
            add(map, "POST /api/editor/drafts/{draftId}/sessions/{sessionId}/messages", "编辑器：向 AI Agent 发消息（可带 @ 提及上下文 mentions，异步工具循环，SSE/轮询获取进度）");
            add(map, "GET /api/editor/drafts/{draftId}/mentions", "编辑器：列出 AI 对话 @ 可引用的分类与草稿细分对象");
            add(map, "GET /api", "公开 API 索引：列出可用接口与调用方式");
            add(map, "POST /api/logs/client-errors", "前端错误上报（脱敏写入本地错误日志）");
            add(map, "POST /api/player-card/assist", "AI 写卡助手：只读取当前剧本公开资料生成角色卡草稿（不保存）");
            add(map, "GET /api/editor/drafts/{draftId}", "编辑器：读取草稿元信息");
            add(map, "DELETE /api/editor/drafts/{draftId}", "编辑器：删除草稿（不触碰静态剧本与运行时存档）");
            add(map, "GET /api/editor/drafts/{draftId}/files", "编辑器：列出草稿文件");
            add(map, "GET /api/editor/drafts/{draftId}/file", "编辑器：读取草稿文件内容");
            add(map, "POST /api/editor/drafts/{draftId}/file", "编辑器：保存草稿文件（产生修订）");
            add(map, "DELETE /api/editor/drafts/{draftId}/file", "编辑器：删除草稿文件（产生修订）");
            add(map, "GET /api/editor/drafts/{draftId}/revisions", "编辑器：列出修订快照");
            add(map, "POST /api/editor/drafts/{draftId}/revisions/{revision}/restore", "编辑器：恢复到指定修订版本");
            add(map, "GET /api/editor/drafts/{draftId}/revisions/{revision}/diff", "编辑器：查看修订差异");
            add(map, "GET /api/editor/drafts/{draftId}/references", "编辑器：列出参考资料");
            add(map, "POST /api/editor/drafts/{draftId}/references", "编辑器：上传参考资料（multipart 字段 file）");
            add(map, "GET /api/editor/drafts/{draftId}/references/content", "编辑器：读取参考资料内容");
            add(map, "DELETE /api/editor/drafts/{draftId}/references", "编辑器：删除参考资料");
            add(map, "POST /api/editor/drafts/{draftId}/references/search", "编辑器：搜索参考资料");
            add(map, "GET /api/editor/preview", "编辑器：查询草稿试玩状态");
            add(map, "POST /api/editor/preview/stop", "编辑器：停止草稿试玩并恢复原剧本");
            add(map, "POST /api/editor/drafts/{draftId}/sessions", "编辑器：新建 AI Agent 会话");
            add(map, "GET /api/editor/drafts/{draftId}/sessions/{sessionId}", "编辑器：读取 AI Agent 会话详情");
            add(map, "DELETE /api/editor/drafts/{draftId}/sessions/{sessionId}", "编辑器：删除 AI Agent 会话");
            add(map, "POST /api/editor/drafts/{draftId}/sessions/{sessionId}/retry", "编辑器：重试当前 AI Agent 会话");
            add(map, "POST /api/editor/drafts/{draftId}/sessions/{sessionId}/cancel", "编辑器：取消当前 AI Agent 运行");
            add(map, "GET /api/editor/drafts/{draftId}/sessions/{sessionId}/stream", "编辑器：SSE 订阅 AI Agent 会话进度");
        return java.util.Collections.unmodifiableMap(map);
    }

    private static void add(Map<String, String> map, String key, String value) {
        map.put(key, value);
    }
}
