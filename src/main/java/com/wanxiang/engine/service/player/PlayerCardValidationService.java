package com.wanxiang.engine.service.player;

import com.wanxiang.engine.entity.Actor;
import com.wanxiang.engine.repo.ActorRepo;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** 主角卡请求校验与解析：字段长度、数值范围、物品、秘密、信念与关系种子。 */
@Component
@RequiredArgsConstructor
public class PlayerCardValidationService {

    private final ActorRepo actorRepo;
    private final PlayerCardOptionsService playerCardOptionsService;

    double weight(Map<String, Object> req, String key, double def, String label) {
        Object v = req.get(key);
        if (v == null) return def;
        double d;
        if (v instanceof Number n) d = n.doubleValue();
        else {
            try { d = Double.parseDouble(String.valueOf(v).trim()); }
            catch (Exception e) { throw new IllegalArgumentException(label + " must be a number"); }
        }
        if (d < 0 || d > 100) throw new IllegalArgumentException(label + " must be between 0 and 100");
        return d;
    }

    Map<String, Object> parseStats(Map<String, Object> req) {
        Map<String, Object> out = new LinkedHashMap<>();
        Map<?, ?> src = null;
        if (req.get("stats") instanceof Map<?, ?> m) src = m;
        for (String key : List.of("hp", "stability")) {
            Object raw = req.get(key);
            if (raw == null && src != null) raw = src.get(key);
            double val = 100;
            if (raw != null) {
                if (raw instanceof Number n) val = n.doubleValue();
                else {
                    try { val = Double.parseDouble(String.valueOf(raw).trim()); }
                    catch (Exception e) { throw new IllegalArgumentException(key + " must be a number"); }
                }
            }
            if (val < 0 || val > 9999) throw new IllegalArgumentException(key + " must be between 0 and 9999");
            out.put(key, val);
        }
        return out;
    }

    List<Map<String, Object>> parseItems(Map<String, Object> req) {
        List<Map<String, Object>> out = new ArrayList<>();
        List<String> worldItems = playerCardOptionsService.worldItemKeys();
        Object raw = req.get("itemsDetailed");
        if (raw instanceof List<?> l) {
            for (Object o : l) {
                if (!(o instanceof Map<?, ?> m)) continue;
                String name = limit(str(m, "name", ""), 80, "Item name");
                if (name.isBlank()) continue;
                int count = 1;
                Object cv = m.get("count");
                if (cv instanceof Number n) count = n.intValue();
                else if (cv != null && !String.valueOf(cv).isBlank()) {
                    try { count = Integer.parseInt(String.valueOf(cv).trim()); }
                    catch (Exception e) { throw new IllegalArgumentException("Item count must be an integer"); }
                }
                if (count < 1 || count > 999) throw new IllegalArgumentException("Item count must be between 1 and 999");
                String worldItem = limit(str(m, "worldItem", ""), 64, "Item worldItem");
                if (!worldItem.isBlank() && !worldItems.contains(worldItem)) {
                    throw new IllegalArgumentException("Unknown worldItem: " + worldItem);
                }
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("name", name);
                row.put("count", count);
                row.put("worldItem", worldItem);
                out.add(row);
                if (out.size() > 20) throw new IllegalArgumentException("Items may contain at most 20 entries");
            }
            return out;
        }
        for (String name : list(req, "items", 20, 80, "Items")) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("name", name);
            row.put("count", 1);
            row.put("worldItem", "");
            out.add(row);
        }
        return out;
    }

    List<Map<String, Object>> parseSecrets(Map<String, Object> req, String customId) {
        List<Map<String, Object>> out = new ArrayList<>();
        Object raw = req.get("secrets");
        if (!(raw instanceof List<?> l)) return out;
        LinkedHashSet<String> ids = new LinkedHashSet<>();
        int n = 0;
        for (Object o : l) {
            if (!(o instanceof Map<?, ?> m)) continue;
            String text = limit(str(m, "text", ""), 300, "Secret text");
            if (text.isBlank()) continue;
            n++;
            List<String> keywords = list(m, "keywords", 5, 40, "Secret keywords");
            if (keywords.isEmpty()) keywords = list(m, "keywordsText", 5, 40, "Secret keywords");
            List<String> knownBy = list(m, "knownBy", 12, 16, "Secret knownBy");
            LinkedHashSet<String> kb = new LinkedHashSet<>();
            kb.add(customId);
            for (String k : knownBy) {
                if (k.equals(customId) || actorRepo.existsById(k)) kb.add(k);
                else throw new IllegalArgumentException("Unknown character in secret knownBy: " + k);
            }
            String id = str(m, "id", "");
            if (!id.matches("^[A-Za-z0-9_]{1,16}$") || ids.contains(id)) {
                id = "s_custom_" + n;
                while (ids.contains(id)) id = "s_custom_" + (n++);
            }
            ids.add(id);
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", id);
            row.put("text", text);
            row.put("keywords", new ArrayList<>(keywords));
            row.put("knownBy", new ArrayList<>(kb));
            out.add(row);
            if (out.size() > 5) throw new IllegalArgumentException("Secrets may contain at most 5 entries");
        }
        return out;
    }

    List<Map<String, Object>> parseBeliefs(Map<String, Object> req) {
        List<Map<String, Object>> out = new ArrayList<>();
        Object raw = req.get("beliefs");
        if (!(raw instanceof List<?> l)) return out;
        for (Object o : l) {
            if (!(o instanceof Map<?, ?> m)) continue;
            String text = limit(str(m, "text", ""), 300, "Belief text");
            if (text.isBlank()) continue;
            String layer = str(m, "layer", "CURRENT").toUpperCase(Locale.ROOT);
            if (!List.of("CORE_WORLDVIEW", "CURRENT", "COMMON").contains(layer)) {
                throw new IllegalArgumentException("Invalid belief layer: " + layer);
            }
            String truth = str(m, "truthValue", "UNKNOWN").toUpperCase(Locale.ROOT);
            if (!List.of("TRUE", "FALSE", "UNKNOWN").contains(truth)) {
                throw new IllegalArgumentException("Invalid belief truthValue: " + truth);
            }
            double certainty = 0.7;
            Object cv = m.get("certainty");
            if (cv instanceof Number num) certainty = num.doubleValue();
            else if (cv != null && !String.valueOf(cv).isBlank()) {
                try { certainty = Double.parseDouble(String.valueOf(cv).trim()); }
                catch (Exception e) { throw new IllegalArgumentException("Belief certainty must be a number"); }
            }
            if (certainty < 0 || certainty > 1) throw new IllegalArgumentException("Belief certainty must be between 0 and 1");
            String source = limit(str(m, "source", ""), 120, "Belief source");
            boolean falsifiable = !(m.get("falsifiable") instanceof Boolean b) || b;
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("text", text);
            row.put("layer", layer);
            row.put("certainty", certainty);
            row.put("truthValue", truth);
            row.put("source", source);
            row.put("falsifiable", falsifiable);
            out.add(row);
            if (out.size() > 10) throw new IllegalArgumentException("Beliefs may contain at most 10 entries");
        }
        return out;
    }

    List<Map<String, Object>> parseRelationSeeds(Map<String, Object> req, String customId) {
        List<Map<String, Object>> out = new ArrayList<>();
        Object raw = req.get("relations");
        if (!(raw instanceof List<?> l)) return out;
        List<String> attitudes = List.of("neutral", "wary", "friendly", "trusted", "hostile", "afraid", "suspicious", "cooperative");
        for (Object o : l) {
            if (!(o instanceof Map<?, ?> m)) continue;
            String subject = str(m, "subject", "");
            if (subject.isBlank()) continue;
            if (subject.equals(customId)) throw new IllegalArgumentException("A character cannot have a relation to itself");
            Actor target = actorRepo.findById(subject)
                    .orElseThrow(() -> new IllegalArgumentException("Unknown relation subject: " + subject));
            String attitude = str(m, "attitude", "neutral").toLowerCase(Locale.ROOT);
            if (!attitudes.contains(attitude)) throw new IllegalArgumentException("Invalid relation attitude: " + attitude);
            String knownAs = limit(str(m, "knownAs", target.getName()), 80, "Relation knownAs");
            String text = limit(str(m, "text", ""), 300, "Relation text");
            String how = limit(str(m, "how", ""), 200, "Relation how");
            boolean knowsIdentity = Boolean.TRUE.equals(m.get("knowsIdentity")) || "true".equalsIgnoreCase(String.valueOf(m.get("knowsIdentity")));
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("source", "seed");
            row.put("observer", customId);
            row.put("subject", subject);
            row.put("topic", "about_other");
            row.put("knownAs", knownAs);
            row.put("knowsIdentity", knowsIdentity);
            row.put("attitude", attitude);
            row.put("text", text);
            row.put("how", how);
            out.add(row);
            if (out.size() > 30) throw new IllegalArgumentException("Relations may contain at most 30 entries");
        }
        return out;
    }

    void ensureNameAvailable(String playerId, String name) {
        for (Actor a : actorRepo.findAll()) {
            if (a.getId().equals(playerId)) continue;
            if (name.equals(a.getName())) throw new IllegalArgumentException("Character name already exists: " + name);
            Object al = a.getData().get("aliases");
            if (al instanceof List<?> ll) for (Object o : ll) {
                if (name.equals(String.valueOf(o))) throw new IllegalArgumentException("Name conflicts with another character alias: " + name);
            }
        }
    }

    static String str(Map<?, ?> m, String key, String def) {
        Object v = m == null ? null : m.get(key);
        if (v == null) return def;
        String s = String.valueOf(v).trim();
        return s.isEmpty() ? def : s;
    }

    static String limit(String s, int max, String label) {
        if (s == null) return "";
        if (s.length() > max) throw new IllegalArgumentException(label + " must be at most " + max + " characters");
        return s.trim();
    }

    static List<String> list(Map<?, ?> m, String key, int maxCount, int maxLen, String label) {
        List<String> out = new ArrayList<>();
        Object v = m == null ? null : m.get(key);
        if (v instanceof List<?> l) {
            for (Object o : l) {
                String s = o == null ? "" : String.valueOf(o).trim();
                if (!s.isBlank()) out.add(s);
            }
        } else if (v != null) {
            for (String s : String.valueOf(v).split("[\\r\\n,，]+")) {
                if (!s.isBlank()) out.add(s.trim());
            }
        }
        if (out.size() > maxCount) throw new IllegalArgumentException(label + " may contain at most " + maxCount + " items");
        for (String s : out) if (s.length() > maxLen) throw new IllegalArgumentException(label + " items must be at most " + maxLen + " characters");
        return out;
    }

    static String currentGoal(Map<?, ?> d) {
        Object mv = d.get("motives");
        if (mv instanceof Map<?, ?> mm && mm.get("current") instanceof Map<?, ?> cm && cm.get("text") != null) {
            return String.valueOf(cm.get("text"));
        }
        return "";
    }

    static String coverField(Map<?, ?> d, String key) {
        Object cov = d.get("cover");
        if (cov instanceof Map<?, ?> cm && cm.get(key) != null) return String.valueOf(cm.get(key));
        return "";
    }

}
