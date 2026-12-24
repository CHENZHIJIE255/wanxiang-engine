package com.wanxiang.engine.editor.tools;
import com.wanxiang.engine.editor.agent.AgentService;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonStreamContext;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;

/** 编辑器校验错误的 JSON 路径/行号定位工具，从 AgentService 抽离的纯函数。 */
@Slf4j
public final class EditorValidationLocator {

    private EditorValidationLocator() {}

    public static Map<String, Integer> jsonLineMap(ObjectMapper om, String content) {
        Map<String, Integer> map = new LinkedHashMap<>();
        if (content == null || content.isBlank()) return map;
        try (JsonParser parser = om.getFactory().createParser(content)) {
            while (!parser.isClosed()) {
                JsonToken token = parser.nextToken();
                if (token == null) break;
                String ptr = jsonPointerFromContext(parser);
                if (!ptr.isEmpty()) {
                    int line = parser.currentLocation() == null ? 0 : parser.currentLocation().getLineNr();
                    map.putIfAbsent(ptr, line);
                }
            }
        } catch (Exception ignored) {
            log.debug("构建 JSON 行号映射失败：{}", ignored.getMessage());
        }
        return map;
    }

    public static String jsonPointerFromContext(JsonParser parser) {
        List<String> parts = new ArrayList<>();
        JsonStreamContext ctx = parser.getParsingContext();
        while (ctx != null) {
            if (ctx.inObject()) {
                String name = ctx.getCurrentName();
                if (name != null) parts.add(name.replace("~", "~0").replace("/", "~1"));
            } else if (ctx.inArray()) {
                int idx = ctx.getCurrentIndex();
                if (idx >= 0) parts.add(String.valueOf(idx));
            }
            ctx = ctx.getParent();
        }
        if (parts.isEmpty()) return "";
        Collections.reverse(parts);
        return "/" + String.join("/", parts);
    }

    public static String fieldToPointer(String field) {
        if (field == null || field.isBlank()) return "";
        String f = field.trim();
        List<String> parts = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        for (int i = 0; i < f.length(); i++) {
            char c = f.charAt(i);
            if (c == '.') {
                if (cur.length() > 0) { parts.add(cur.toString()); cur.setLength(0); }
            } else if (c == '[') {
                if (cur.length() > 0) { parts.add(cur.toString()); cur.setLength(0); }
                int j = f.indexOf(']', i);
                if (j > i) { parts.add(f.substring(i + 1, j).trim()); i = j; }
            } else {
                cur.append(c);
            }
        }
        if (cur.length() > 0) parts.add(cur.toString());
        if (parts.isEmpty()) return "";
        StringBuilder ptr = new StringBuilder();
        for (String p : parts) {
            if (p == null || p.isBlank()) continue;
            ptr.append('/').append(p.trim().replace("~", "~0").replace("/", "~1"));
        }
        return ptr.toString();
    }

    public static String leafFieldName(String field) {
        if (field == null || field.isBlank()) return "";
        String f = field.trim();
        int dot = f.lastIndexOf('.');
        String tail = dot >= 0 ? f.substring(dot + 1) : f;
        int bracket = tail.indexOf('[');
        if (bracket >= 0) tail = tail.substring(0, bracket);
        return tail.trim();
    }
}
