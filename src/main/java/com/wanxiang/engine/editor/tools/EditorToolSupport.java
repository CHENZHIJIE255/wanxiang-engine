package com.wanxiang.engine.editor.tools;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 编辑器工具共享的 JSON Pointer、patch、序列化辅助。 */
final class EditorToolSupport {

    private EditorToolSupport() {}

    static String toJsonSafe(ObjectMapper om, Object value) {
        try { return om.writeValueAsString(value == null ? Map.of() : value); }
        catch (Exception e) { return "{}"; }
    }

    static List<String> pointerTokens(String pointer) {
        if (pointer == null) return List.of();
        String p = pointer.trim();
        if (p.isEmpty()) return List.of();
        if (!p.startsWith("/")) throw new IllegalArgumentException("JSON Pointer must start with '/': " + pointer);
        String[] raw = p.substring(1).split("/", -1);
        List<String> tokens = new ArrayList<>();
        for (String t : raw) tokens.add(t.replace("~1", "/").replace("~0", "~"));
        return tokens;
    }

    static String parentPointer(List<String> tokens) {
        if (tokens == null || tokens.size() <= 1) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < tokens.size() - 1; i++) {
            sb.append('/').append(tokens.get(i).replace("~", "~0").replace("/", "~1"));
        }
        return sb.toString();
    }

    static JsonNode jsonPointer(JsonNode root, String pointer) {
        List<String> tokens = pointerTokens(pointer);
        JsonNode cur = root;
        for (String t : tokens) {
            if (cur == null || cur.isMissingNode()) {
                throw new IllegalArgumentException("JSON pointer not found: " + pointer);
            }
            if (cur.isObject()) {
                if (!cur.has(t)) {
                    throw new IllegalArgumentException("JSON pointer not found: " + pointer + " (missing key '" + t + "')");
                }
                cur = cur.get(t);
            } else if (cur.isArray()) {
                int idx;
                try {
                    idx = Integer.parseInt(t);
                } catch (Exception e) {
                    throw new IllegalArgumentException("JSON pointer not found: " + pointer + " (invalid array index '" + t + "')");
                }
                if (idx < 0 || idx >= cur.size()) {
                    throw new IllegalArgumentException("JSON pointer not found: " + pointer + " (array index out of range: " + idx + ")");
                }
                cur = cur.get(idx);
            } else {
                throw new IllegalArgumentException("JSON pointer not found: " + pointer + " (cannot descend into scalar at '" + t + "')");
            }
        }
        return cur;
    }

    static int arrayIndexToken(String token, int size, String pointer, boolean forDelete) {
        if ("-".equals(token) && !forDelete) return size;
        int idx;
        try {
            idx = Integer.parseInt(token);
        } catch (Exception e) {
            throw new IllegalArgumentException("Invalid array index '" + token + "' in pointer: " + pointer);
        }
        if (idx < 0 || (forDelete ? idx >= size : idx > size)) {
            throw new IllegalArgumentException("Array index out of range in pointer: " + pointer + " (size " + size + ")");
        }
        return idx;
    }

    static String applyJsonPatchText(ObjectMapper om, String content, String pointer, String op, JsonNode value, boolean hasValue) {
        JsonNode root;
        try {
            root = om.readTree(content == null || content.isBlank() ? "{}" : content);
        } catch (Exception e) {
            throw new IllegalArgumentException("Invalid JSON: " + e.getMessage());
        }
        if (root == null || root.isMissingNode()) throw new IllegalArgumentException("Empty JSON document");
        String operation = op == null || op.isBlank() ? "set" : op.trim().toLowerCase(Locale.ROOT);
        List<String> tokens = pointerTokens(pointer);
        if ("set".equals(operation) || "append".equals(operation)) {
            if (!hasValue) throw new IllegalArgumentException("value is required for op=" + operation);
        } else if (!"delete".equals(operation)) {
            throw new IllegalArgumentException("Unsupported JSON patch op: " + operation + " (expected set, delete or append)");
        }
        JsonNode val = value == null ? om.nullNode() : value.deepCopy();
        if ("append".equals(operation)) {
            JsonNode target = jsonPointer(root, pointer == null ? "" : pointer);
            if (!(target instanceof ArrayNode arr)) {
                throw new IllegalArgumentException("op=append target must be a JSON array: " + pointer);
            }
            arr.add(val);
        } else if ("delete".equals(operation)) {
            if (tokens.isEmpty()) throw new IllegalArgumentException("Cannot delete the root JSON document");
            JsonNode parent = jsonPointer(root, parentPointer(tokens));
            String last = tokens.get(tokens.size() - 1);
            if (parent instanceof ObjectNode obj) {
                if (!obj.has(last)) throw new IllegalArgumentException("JSON pointer not found: " + pointer);
                obj.remove(last);
            } else if (parent instanceof ArrayNode arr) {
                int idx = arrayIndexToken(last, arr.size(), pointer, true);
                arr.remove(idx);
            } else {
                throw new IllegalArgumentException("Cannot delete from non-container at " + pointer);
            }
        } else {
            if (tokens.isEmpty()) {
                root = val;
            } else {
                JsonNode parent = jsonPointer(root, parentPointer(tokens));
                String last = tokens.get(tokens.size() - 1);
                if (parent instanceof ObjectNode obj) {
                    obj.set(last, val);
                } else if (parent instanceof ArrayNode arr) {
                    int idx = arrayIndexToken(last, arr.size(), pointer, false);
                    if (idx == arr.size()) arr.add(val);
                    else arr.set(idx, val);
                } else {
                    throw new IllegalArgumentException("Cannot set field on non-container at " + pointer);
                }
            }
        }
        try {
            return om.writerWithDefaultPrettyPrinter().writeValueAsString(root) + "\n";
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    static int countOccurrencesText(String text, String sub) {
        if (text == null || sub == null || sub.isEmpty()) return 0;
        int count = 0;
        int idx = 0;
        while ((idx = text.indexOf(sub, idx)) >= 0) {
            count++;
            idx += sub.length();
        }
        return count;
    }

    static String applyTextPatch(String content, String oldText, String newText, boolean replaceAll, String file) {
        int count = countOccurrencesText(content, oldText);
        if (count == 0) throw new IllegalArgumentException("oldText was not found in " + file);
        if (!replaceAll && count > 1) {
            throw new IllegalArgumentException("oldText occurs " + count + " times in " + file + "; provide more context or set replaceAll=true");
        }
        String repl = newText == null ? "" : newText;
        return replaceAll ? content.replace(oldText, repl)
                : content.replaceFirst(Pattern.quote(oldText), Matcher.quoteReplacement(repl));
    }


    static String mapArg(Map<?, ?> m, String... keys) {
        if (m == null) return "";
        for (String k : keys) {
            Object v = m.get(k);
            if (v != null) return String.valueOf(v).trim();
        }
        return "";
    }

    static boolean mapBool(Map<?, ?> m, String... keys) {
        if (m == null) return false;
        for (String k : keys) {
            Object v = m.get(k);
            if (v instanceof Boolean b) return b;
            if (v != null && ("true".equalsIgnoreCase(String.valueOf(v)) || "1".equals(String.valueOf(v)))) return true;
        }
        return false;
    }
}
