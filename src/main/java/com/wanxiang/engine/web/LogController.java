package com.wanxiang.engine.web;

import com.wanxiang.engine.service.LocalLogService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/** 本地错误日志查看（内网工具）：只返回 JSONL 错误日志尾部，不含请求正文/密钥 */
@RestController
@RequestMapping("/api/logs")
@RequiredArgsConstructor
public class LogController {

    private final LocalLogService localLog;

    @GetMapping("/errors")
    public Map<String, Object> errors(@RequestParam(defaultValue = "100") int limit) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("dir", localLog.logsDirPath().toString());
        out.put("errors", localLog.recentErrors(limit));
        return out;
    }

    /** 前端未捕获错误上报：只记录脱敏后的错误摘要/堆栈，不接受请求正文或密钥 */
    @PostMapping("/client-errors")
    public Map<String, Object> clientError(@RequestBody(required = false) Map<String, Object> body) {
        String message = limit(body == null ? null : body.get("message"), 1000);
        if (message.isBlank()) return Map.of("ok", true);
        Map<String, Object> context = new LinkedHashMap<>();
        context.put("source", limit(body.get("source"), 80));
        context.put("path", limit(body.get("path"), 300));
        String stack = limit(body.get("stack"), 4000);
        if (!stack.isBlank()) context.put("clientStack", stack);
        localLog.warn("frontend", message, context);
        return Map.of("ok", true);
    }

    private static String limit(Object raw, int max) {
        if (raw == null) return "";
        String s = String.valueOf(raw).trim();
        return s.length() > max ? s.substring(0, max) : s;
    }
}
