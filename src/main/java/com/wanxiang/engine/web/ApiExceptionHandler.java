package com.wanxiang.engine.web;

import com.wanxiang.engine.service.LocalLogService;
import com.wanxiang.engine.support.LogRedactor;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.LinkedHashMap;
import java.util.Map;

/** 把后端错误信息以英文返回给前端，同时写入本地错误日志 data/logs/error-YYYY-MM-DD.log */
@Slf4j
@RestControllerAdvice
@RequiredArgsConstructor
public class ApiExceptionHandler {

    private final LocalLogService localLog;

    private Map<String, Object> requestContext(HttpServletRequest request, int status) {
        Map<String, Object> ctx = new LinkedHashMap<>();
        if (request != null) {
            ctx.put("httpStatus", status);
            ctx.put("method", request.getMethod());
            ctx.put("path", request.getRequestURI());
        }
        return ctx;
    }

    @ExceptionHandler(org.springframework.web.servlet.resource.NoResourceFoundException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public Map<String, Object> handleNotFound(HttpServletRequest request) {
        return Map.of("error", "not found");
    }

    /** SSE 客户端断开/响应已不可用时不再写 JSON 错误体，也不记为系统错误 */
    @ExceptionHandler(org.springframework.web.context.request.async.AsyncRequestNotUsableException.class)
    public void handleAsyncNotUsable() {
    }

    /** SSE/异步请求正常超时（例如浏览器关闭或连接回收）：不写 JSON 错误体，不记为 500 错误 */
    @ExceptionHandler(org.springframework.web.context.request.async.AsyncRequestTimeoutException.class)
    public void handleAsyncTimeout() {
    }

    @ExceptionHandler(org.springframework.web.server.ResponseStatusException.class)
    public ResponseEntity<Map<String, Object>> handleStatus(
            org.springframework.web.server.ResponseStatusException e, HttpServletRequest request) {
        int status = e.getStatusCode().value();
        String msg = e.getReason() == null ? e.getMessage() : e.getReason();
        if (msg == null || msg.isBlank()) msg = "Request failed";
        msg = LogRedactor.redact(msg);
        localLog.warn("api", msg, requestContext(request, status));
        return org.springframework.http.ResponseEntity.status(e.getStatusCode())
                .body(Map.of("error", msg));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Map<String, Object> handleBadRequest(IllegalArgumentException e, HttpServletRequest request) {
        String msg = e.getMessage() == null ? "Bad request" : LogRedactor.redact(e.getMessage());
        localLog.warn("api", msg, requestContext(request, 400));
        return Map.of("error", msg);
    }

    @ExceptionHandler(IllegalStateException.class)
    @ResponseStatus(HttpStatus.INTERNAL_SERVER_ERROR)
    public Map<String, Object> handleState(IllegalStateException e, HttpServletRequest request) {
        String msg = e.getMessage() == null ? "Internal server error" : LogRedactor.redact(e.getMessage());
        log.error("请求失败：{}", msg);
        localLog.error("api", msg, e, requestContext(request, 500));
        return Map.of("error", msg);
    }

    @ExceptionHandler(Exception.class)
    @ResponseStatus(HttpStatus.INTERNAL_SERVER_ERROR)
    public Map<String, Object> handleOther(Exception e, HttpServletRequest request) {
        String msg = LogRedactor.redact(e.getClass().getSimpleName() + ": " + e.getMessage());
        log.error("请求失败：{}", msg);
        localLog.error("api", msg, e, requestContext(request, 500));
        return Map.of("error", msg);
    }
}
