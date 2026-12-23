package com.wanxiang.engine.editor.draft;

import com.github.difflib.DiffUtils;
import com.github.difflib.patch.AbstractDelta;
import com.github.difflib.patch.Chunk;
import com.github.difflib.patch.DeltaType;
import com.github.difflib.patch.Patch;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 草稿修订 diff 的纯文本行级计算工具，从 DraftService 抽离。 */
final class DraftDiffUtils {

    private DraftDiffUtils() {}

    static List<String> splitLines(String text) {
        if (text == null || text.isEmpty()) return List.of();
        String[] parts = text.split("\n", -1);
        int len = parts.length;
        if (len > 0 && parts[len - 1].isEmpty()) len--;
        List<String> out = new ArrayList<>(len);
        for (int i = 0; i < len; i++) out.add(parts[i].endsWith("\r") ? parts[i].substring(0, parts[i].length() - 1) : parts[i]);
        return out;
    }

    static Map<String, Object> diffLine(String type, String text, Integer oldLine, Integer newLine) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("type", type);
        m.put("text", text == null ? "" : text);
        if (oldLine != null) m.put("oldLine", oldLine);
        if (newLine != null) m.put("newLine", newLine);
        return m;
    }

    static List<Map<String, Object>> diffLines(List<String> a, List<String> b) {
        Patch<String> patch = DiffUtils.diff(a, b);
        List<Map<String, Object>> out = new ArrayList<>();
        int oldLine = 1;
        int newLine = 1;
        int aPos = 0;
        for (AbstractDelta<String> delta : patch.getDeltas()) {
            Chunk<String> source = delta.getSource();
            Chunk<String> target = delta.getTarget();
            int srcStart = source.getPosition();
            while (aPos < srcStart && aPos < a.size()) {
                out.add(diffLine("same", a.get(aPos), oldLine++, newLine++));
                aPos++;
            }
            DeltaType type = delta.getType();
            if (type == DeltaType.CHANGE || type == DeltaType.DELETE) {
                for (String line : source.getLines()) out.add(diffLine("del", line, oldLine++, null));
                aPos = srcStart + source.size();
            }
            if (type == DeltaType.CHANGE || type == DeltaType.INSERT) {
                for (String line : target.getLines()) out.add(diffLine("add", line, null, newLine++));
            } else if (type == DeltaType.EQUAL) {
                for (String line : source.getLines()) out.add(diffLine("same", line, oldLine++, newLine++));
                aPos = srcStart + source.size();
            }
        }
        while (aPos < a.size()) {
            out.add(diffLine("same", a.get(aPos), oldLine++, newLine++));
            aPos++;
        }
        return out;
    }
}
