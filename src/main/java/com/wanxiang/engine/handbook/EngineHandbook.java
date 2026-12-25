package com.wanxiang.engine.handbook;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.wanxiang.engine.scenario.FieldRule;
import com.wanxiang.engine.scenario.HandbookDoc;
import com.wanxiang.engine.scenario.ValidationCode;

import java.lang.reflect.Field;
import java.lang.reflect.GenericArrayType;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.lang.reflect.WildcardType;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * 只读引擎百科：由注解 {@link HandbookDoc} + {@link FieldRule} + 模型反射生成字段结构与机器约束，
 * 并合并 handbook/zh-CN 与 handbook/en 两个语言目录里的纯语言文本（每个文件只包含一种语言）。
 * 加载后不可变，可安全跨线程共享。
 */
public final class EngineHandbook {

    private static final List<String> CORE_FILES = List.of(
            "concepts.md", "pipeline.md", "secrets.md", "rules.md", "constraints.md");
    private static final String ERRORS_FILE = "errors.md";
    private static final List<String> LOCALES = List.of("zh-CN", "en");
    private static final List<String> CORE_KEYS = List.of(
            "category", "title", "summary", "body", "limit", "consequence",
            "related", "aliases", "audience");
    private static final List<String> FIELD_KEYS = List.of(
            "stage", "scope", "summary", "body", "limit", "consequence",
            "related", "aliases", "audience");
    private static final List<String> ERROR_KEYS = List.of(
            "summary", "body", "aliases", "audience");

    private static volatile EngineHandbook defaultInstance;

    private final List<HandbookEntry> entries;
    private final Map<String, HandbookEntry> byId = new LinkedHashMap<>();
    private final Map<String, List<HandbookEntry>> fieldByKey = new LinkedHashMap<>();
    private final Map<String, List<HandbookEntry>> errorIndex = new LinkedHashMap<>();
    private final Map<String, Integer> categoryCounts = new LinkedHashMap<>();
    private static final Map<String, List<String>> ERROR_CODES_BY_DOC = buildErrorCodesByDoc();

    private EngineHandbook(List<HandbookEntry> entries) {
        this.entries = List.copyOf(entries);
        for (HandbookEntry entry : this.entries) {
            if (byId.putIfAbsent(entry.id(), entry) != null) {
                throw new IllegalStateException("Duplicate handbook entry id: " + entry.id());
            }
            String category = entry.category() == null ? "" : entry.category();
            categoryCounts.merge(category, 1, Integer::sum);
            if (entry.isField()) {
                addFieldKeys(entry);
            }
            if (entry.id() != null && entry.id().startsWith("errors.")) {
                errorIndex.computeIfAbsent(entry.id().substring("errors.".length()), k -> new ArrayList<>()).add(entry);
            }
        }
        fieldByKey.replaceAll((k, v) -> List.copyOf(v));
        errorIndex.replaceAll((k, v) -> List.copyOf(v));
        validateReferences();
    }

    /** 进程级默认实例（懒加载）；加载失败直接抛出，避免静默返回残缺百科。 */
    public static EngineHandbook getInstance() {
        EngineHandbook local = defaultInstance;
        if (local == null) {
            synchronized (EngineHandbook.class) {
                local = defaultInstance;
                if (local == null) {
                    defaultInstance = local = load();
                }
            }
        }
        return local;
    }

    /** 从 classpath:handbook/zh-CN 与 handbook/en + 模型反射加载百科。 */
    public static EngineHandbook load() {
        try {
            List<HandbookEntry> all = new ArrayList<>();
            for (String file : CORE_FILES) {
                all.addAll(loadCoreFile(file));
            }
            all.addAll(loadFieldEntries());
            all.addAll(loadErrorEntries());
            return new EngineHandbook(all);
        } catch (IllegalStateException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("Failed to load engine handbook: " + e.getMessage(), e);
        }
    }

    private record LocalizedSection(String name, HandbookTextParser.Section zh, HandbookTextParser.Section en) {}

    private static List<LocalizedSection> readLocalizedSections(String relativePath, List<String> allowedKeys) {
        Map<String, HandbookTextParser.Section> zh = indexSections(
                HandbookTextParser.read("handbook/zh-CN/" + relativePath, allowedKeys), relativePath, "zh-CN");
        Map<String, HandbookTextParser.Section> en = indexSections(
                HandbookTextParser.read("handbook/en/" + relativePath, allowedKeys), relativePath, "en");
        List<LocalizedSection> out = new ArrayList<>();
        for (Map.Entry<String, HandbookTextParser.Section> entry : zh.entrySet()) {
            HandbookTextParser.Section enSec = en.remove(entry.getKey());
            if (enSec == null) {
                throw new IllegalStateException(relativePath + "#" + entry.getKey() + " exists in zh-CN but not en");
            }
            out.add(new LocalizedSection(entry.getKey(), entry.getValue(), enSec));
        }
        if (!en.isEmpty()) {
            throw new IllegalStateException(relativePath + " has en-only section(s): " + en.keySet());
        }
        return out;
    }

    private static Map<String, HandbookTextParser.Section> indexSections(List<HandbookTextParser.Section> sections,
                                                                        String file, String locale) {
        Map<String, HandbookTextParser.Section> map = new LinkedHashMap<>();
        for (HandbookTextParser.Section sec : sections) {
            if (map.put(sec.name(), sec) != null) {
                throw new IllegalStateException(file + " (" + locale + ") duplicate section: " + sec.name());
            }
        }
        return map;
    }

    private static List<HandbookEntry> loadCoreFile(String file) {
        List<LocalizedSection> sections = readLocalizedSections(file, CORE_KEYS);
        List<HandbookEntry> out = new ArrayList<>();
        for (LocalizedSection sec : sections) {
            String id = sec.name();
            String category = shared(sec, "category", file);
            LocalizedText title = localizedText(sec, "title", true, file);
            LocalizedText summary = localizedText(sec, "summary", true, file);
            LocalizedText body = localizedText(sec, "body", false, file);
            List<String> audience = audience(sec, file);
            out.add(new HandbookEntry.ConceptEntry(
                    id, category, title, summary, body,
                    localizedLists(sec, "limit", file),
                    localizedLists(sec, "consequence", file),
                    splitCsv(shared(sec, "related", file)),
                    errorCodesFor(id),
                    splitCsv(shared(sec, "aliases", file)),
                    audience
            ));
        }
        return out;
    }

    private static List<HandbookEntry> loadFieldEntries() {
        List<HandbookEntry> out = new ArrayList<>();
        for (Class<?> cls : HandbookModels.CLASSES) {
            HandbookDoc doc = cls.getAnnotation(HandbookDoc.class);
            if (doc == null) {
                throw new IllegalStateException("Missing @HandbookDoc on model class: " + cls.getName());
            }
            String path = doc.value().trim();
            if (!path.startsWith("fields/") || path.length() <= "fields/".length()) {
                throw new IllegalStateException("Invalid @HandbookDoc path on " + cls.getSimpleName() + ": " + path);
            }
            String owner = path.substring("fields/".length()).replace('/', '.');
            String relative = path + ".md";
            List<LocalizedSection> sections = readLocalizedSections(relative, FIELD_KEYS);
            Map<String, LocalizedSection> byName = new LinkedHashMap<>();
            for (LocalizedSection sec : sections) byName.put(sec.name(), sec);
            for (Field field : cls.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers()) || field.isSynthetic()) continue;
                if (field.isAnnotationPresent(JsonIgnore.class)) continue;
                String jsonName = jsonName(field);
                LocalizedSection sec = byName.remove(jsonName);
                if (sec == null) {
                    throw new IllegalStateException("Missing handbook section for field " + owner + "." + jsonName
                            + " (" + cls.getSimpleName() + ") in " + relative);
                }
                FieldRule rule = field.getAnnotation(FieldRule.class);
                validateFieldRule(rule, owner, jsonName);
                Requirement requirement = requirementOf(rule);
                String stage = shared(sec, "stage", relative);
                String scope = shared(sec, "scope", relative);
                String fieldId = "fields." + owner + "." + jsonName;
                out.add(new HandbookEntry.FieldEntry(
                        fieldId,
                        owner,
                        jsonName,
                        scope,
                        stage,
                        describeType(field.getGenericType()),
                        requirement,
                        rule == null || rule.allowedValues().length == 0
                                ? List.of() : Arrays.asList(rule.allowedValues()),
                        localizedText(sec, "summary", true, relative),
                        localizedText(sec, "body", false, relative),
                        fieldLimits(localizedLists(sec, "limit", relative), rule),
                        localizedLists(sec, "consequence", relative),
                        splitCsv(shared(sec, "related", relative)),
                        errorCodesFor(fieldId),
                        splitCsv(shared(sec, "aliases", relative)),
                        audience(sec, relative)
                ));
            }
            if (!byName.isEmpty()) {
                throw new IllegalStateException("Stale/unknown handbook field section(s) in " + relative
                        + ": " + String.join(", ", byName.keySet()));
            }
        }
        return out;
    }

    private static List<HandbookEntry> loadErrorEntries() {
        List<LocalizedSection> sections = readLocalizedSections(ERRORS_FILE, ERROR_KEYS);
        Map<String, LocalizedSection> byCode = new LinkedHashMap<>();
        for (LocalizedSection sec : sections) byCode.put(sec.name(), sec);
        List<HandbookEntry> out = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (ValidationCode code : ValidationCode.values()) {
            if (code == ValidationCode.NONE) continue;
            seen.add(code.code());
            LocalizedSection sec = byCode.get(code.code());
            if (sec == null) {
                throw new IllegalStateException("Missing prose section in " + ERRORS_FILE + " for ValidationCode "
                        + code.name() + " (" + code.code() + ")");
            }
            out.add(new HandbookEntry.ErrorEntry(
                    code.code(),
                    code.isWarning() ? "warning" : "error",
                    localizedText(sec, "summary", true, ERRORS_FILE),
                    localizedText(sec, "body", false, ERRORS_FILE),
                    code.relatedDocs(),
                    splitCsv(shared(sec, "aliases", ERRORS_FILE)),
                    audience(sec, ERRORS_FILE)
            ));
        }
        List<String> stale = new ArrayList<>();
        for (String code : byCode.keySet()) {
            if (!seen.contains(code)) stale.add(code);
        }
        if (!stale.isEmpty()) {
            throw new IllegalStateException("Stale/unknown sections in " + ERRORS_FILE + " not in ValidationCode: " + stale);
        }
        return out;
    }

    private static String shared(LocalizedSection sec, String key, String file) {
        String zh = sec.zh().first(key).trim();
        String en = sec.en().first(key).trim();
        if (!zh.equals(en)) {
            throw new IllegalStateException(file + "#" + sec.name() + " key " + key
                    + " must match between zh-CN and en (zh=\"" + zh + "\", en=\"" + en + "\")");
        }
        return zh;
    }

    private static List<String> audience(LocalizedSection sec, String file) {
        String raw = shared(sec, "audience", file);
        List<String> audience = raw.isBlank() ? List.of("editor", "author") : splitCsv(raw);
        if (audience.isEmpty()) throw new IllegalStateException(file + "#" + sec.name() + " has empty audience");
        return audience;
    }

    private static LocalizedText localizedText(LocalizedSection sec, String key, boolean required, String file) {
        String zh = sec.zh().first(key).trim();
        String en = sec.en().first(key).trim();
        if (zh.isEmpty() && en.isEmpty()) {
            if (required) throw new IllegalStateException(file + "#" + sec.name() + " is missing " + key + " text");
            return LocalizedText.empty();
        }
        if (zh.isEmpty() || en.isEmpty()) {
            throw new IllegalStateException(file + "#" + sec.name() + " must provide " + key
                    + " in both zh-CN and en");
        }
        return new LocalizedText(zh, en);
    }

    private static LocalizedLines localizedLists(LocalizedSection sec, String key, String file) {
        List<String> zh = sec.zh().all(key).stream().map(String::trim).filter(s -> !s.isEmpty()).toList();
        List<String> en = sec.en().all(key).stream().map(String::trim).filter(s -> !s.isEmpty()).toList();
        if (zh.isEmpty() && en.isEmpty()) return LocalizedLines.empty();
        if (zh.isEmpty() || en.isEmpty()) {
            throw new IllegalStateException(file + "#" + sec.name() + " must provide " + key
                    + " in both zh-CN and en");
        }
        return new LocalizedLines(zh, en);
    }

    private static Map<String, List<String>> buildErrorCodesByDoc() {
        Map<String, List<String>> out = new LinkedHashMap<>();
        for (ValidationCode code : ValidationCode.values()) {
            if (code == ValidationCode.NONE) continue;
            for (String doc : code.relatedDocs()) {
                out.computeIfAbsent(doc, k -> new ArrayList<>()).add(code.code());
            }
        }
        Map<String, List<String>> copy = new LinkedHashMap<>();
        out.forEach((k, v) -> copy.put(k, List.copyOf(new LinkedHashSet<>(v))));
        return Collections.unmodifiableMap(copy);
    }

    private static List<String> errorCodesFor(String docId) {
        return ERROR_CODES_BY_DOC.getOrDefault(docId, List.of());
    }

    private static Requirement requirementOf(FieldRule rule) {
        if (rule == null || rule.required() == ValidationCode.NONE) return Requirement.OPTIONAL;
        return rule.required().isWarning() ? Requirement.WARNING : Requirement.ERROR;
    }

    private static void validateFieldRule(FieldRule rule, String owner, String fieldName) {
        if (rule == null) return;
        String where = owner + "." + fieldName;
        if (rule.maxLength() > 0 && rule.maxLengthCode() == ValidationCode.NONE) {
            throw new IllegalStateException("FieldRule maxLength requires maxLengthCode on " + where);
        }
        if (rule.allowedValues().length > 0 && rule.allowedValuesCode() == ValidationCode.NONE) {
            throw new IllegalStateException("FieldRule allowedValues requires allowedValuesCode on " + where);
        }
        if (rule.required() != ValidationCode.NONE) {
            String fieldId = "fields." + owner + "." + fieldName;
            if (!rule.required().relatedDocs().contains(fieldId)) {
                throw new IllegalStateException("ValidationCode " + rule.required().name()
                        + " does not map to field " + fieldId + " in relatedDocs");
            }
        }
    }

    private static LocalizedLines fieldLimits(LocalizedLines base, FieldRule rule) {
        List<String> zh = new ArrayList<>(base.zhCn());
        List<String> en = new ArrayList<>(base.en());
        if (rule != null) {
            if (rule.idFormat()) {
                zh.add("ID：1–16 字符，仅字母/数字/下划线/连字符");
                en.add("ID: 1-16 chars, letters/digits/underscore/hyphen");
            }
            if (rule.maxLength() > 0) {
                zh.add("最大长度：" + rule.maxLength() + " 字符");
                en.add("maxLength: " + rule.maxLength() + " chars");
            }
            if (rule.allowedValues().length > 0) {
                zh.add("允许值：" + String.join("、", rule.allowedValues()));
                en.add("allowedValues: " + String.join(", ", rule.allowedValues()));
            }
        }
        if (zh.isEmpty() && en.isEmpty()) return LocalizedLines.empty();
        return new LocalizedLines(zh, en);
    }

    private static String jsonName(Field field) {
        JsonProperty prop = field.getAnnotation(JsonProperty.class);
        if (prop != null && !prop.value().isBlank()) return prop.value().trim();
        return field.getName();
    }

    private static String describeType(Type type) {
        if (type instanceof Class<?> cls) {
            if (cls == String.class) return "string";
            if (cls == int.class || cls == Integer.class || cls == long.class || cls == Long.class) return "integer";
            if (cls == double.class || cls == Double.class || cls == float.class || cls == Float.class) return "number";
            if (cls == boolean.class || cls == Boolean.class) return "boolean";
            if (cls == Object.class) return "any";
            if (cls.isEnum()) return "enum";
            return "object";
        }
        if (type instanceof ParameterizedType pt) {
            Class<?> raw = (Class<?>) pt.getRawType();
            Type[] args = pt.getActualTypeArguments();
            if (Collection.class.isAssignableFrom(raw)) {
                return "array(" + (args.length > 0 ? describeType(args[0]) : "any") + ")";
            }
            if (Map.class.isAssignableFrom(raw)) {
                String key = args.length > 0 ? describeType(args[0]) : "string";
                String value = args.length > 1 ? describeType(args[1]) : "any";
                return "map(" + key + ", " + value + ")";
            }
            return "object";
        }
        if (type instanceof GenericArrayType gat) {
            return "array(" + describeType(gat.getGenericComponentType()) + ")";
        }
        if (type instanceof WildcardType) return "any";
        return "any";
    }

    private void validateReferences() {
        List<String> broken = new ArrayList<>();
        for (HandbookEntry entry : entries) {
            for (String related : entry.related()) {
                if (!byId.containsKey(related)) broken.add(entry.id() + " -> related " + related);
            }
            for (String code : entry.errorCodes()) {
                if (!byId.containsKey("errors." + code)) broken.add(entry.id() + " -> error " + code);
            }
        }
        if (!broken.isEmpty()) {
            throw new IllegalStateException("Broken handbook references:\n" + String.join("\n", broken));
        }
    }

    public List<HandbookEntry> all() {
        return entries;
    }

    public int size() {
        return entries.size();
    }

    public Map<String, Integer> categoryCounts() {
        return Collections.unmodifiableMap(categoryCounts);
    }

    public Optional<HandbookEntry> byId(String id) {
        if (id == null) return Optional.empty();
        return Optional.ofNullable(byId.get(id.trim()));
    }

    /** 按校验错误码查询 errors.&lt;code&gt; 词条。 */
    public Optional<HandbookEntry> forErrorCode(String code) {
        if (code == null || code.isBlank()) return Optional.empty();
        String clean = code.trim();
        if (clean.startsWith("errors.")) clean = clean.substring("errors.".length());
        List<HandbookEntry> hits = errorIndex.get(clean);
        return hits == null || hits.isEmpty() ? Optional.empty() : Optional.of(hits.get(0));
    }

    public List<HandbookEntry> fieldEntries() {
        return entries.stream().filter(HandbookEntry::isField).toList();
    }

    public List<HandbookEntry> findFields(String query) {
        if (query == null || query.isBlank()) return List.of();
        String raw = query.trim();
        if (raw.startsWith("fields.")) raw = raw.substring("fields.".length());
        final String q = raw;
        String lower = q.toLowerCase(Locale.ROOT);
        LinkedHashSet<HandbookEntry> out = new LinkedHashSet<>();
        List<HandbookEntry> exact = fieldByKey.get(lower);
        if (exact != null) out.addAll(exact);
        if (out.isEmpty()) {
            for (HandbookEntry entry : entries) {
                if (!entry.isField()) continue;
                String path = entry.fieldPath();
                if (path != null && path.equalsIgnoreCase(q)) {
                    out.add(entry);
                    continue;
                }
                if (entry.field() != null && entry.field().equalsIgnoreCase(q)) out.add(entry);
            }
        }
        return out.stream()
                .sorted(Comparator.comparingInt((HandbookEntry e) -> {
                    String path = e.fieldPath();
                    if (path != null && path.equalsIgnoreCase(q)) return 0;
                    if (e.field() != null && e.field().equalsIgnoreCase(q)) return 1;
                    return 2;
                }).thenComparing(HandbookEntry::id))
                .toList();
    }

    public List<HandbookEntry> search(String query, String category, String audience, int limit) {
        int max = Math.max(1, Math.min(100, limit));
        if (query == null || query.isBlank()) return List.of();
        String q = query.trim().toLowerCase(Locale.ROOT);
        List<String> tokens = tokenize(q);
        String cat = category == null ? "" : category.trim().toLowerCase(Locale.ROOT);
        String aud = audience == null ? "" : audience.trim().toLowerCase(Locale.ROOT);
        List<Scored> scored = new ArrayList<>();
        int order = 0;
        for (HandbookEntry entry : entries) {
            order++;
            if (!cat.isBlank() && !cat.equalsIgnoreCase(entry.category())) continue;
            if (!aud.isBlank() && entry.audience().stream().noneMatch(a -> a.equalsIgnoreCase(aud))) continue;
            int score = score(entry, q, tokens);
            if (score > 0) scored.add(new Scored(entry, score, order));
        }
        scored.sort(Comparator.comparingInt(Scored::score).reversed().thenComparingInt(Scored::order));
        List<HandbookEntry> out = new ArrayList<>();
        for (Scored s : scored) {
            if (out.size() >= max) break;
            out.add(s.entry());
        }
        return out;
    }

    private int score(HandbookEntry entry, String q, List<String> tokens) {
        String id = lower(entry.id());
        String fieldPath = lower(entry.fieldPath());
        String fieldName = lower(entry.field());
        String title = lower(entry.title("en") + " " + entry.title("zh-CN"));
        String summary = lower(entry.summary("en") + " " + entry.summary("zh-CN"));
        String body = lower(entry.body("en") + " " + entry.body("zh-CN"));
        String aliases = lower(String.join(" ", entry.aliases()));
        String errors = lower(String.join(" ", entry.errorCodes()));
        String owner = lower(entry.owner());
        String scope = lower(entry.scope());
        String consequences = lower(joinLists(entry.consequences()));
        String limits = lower(joinLists(entry.limits()));

        int score = 0;
        if (id.equals(q) || q.equals(fieldPath)) score += 120;
        if (q.equals(fieldName) || q.equals(entry.id()) || q.equals(entry.id().replace("errors.", ""))) score += 90;
        if (q.equalsIgnoreCase(String.valueOf(entry.owner()))) score += 20;
        if (!q.isEmpty()) {
            if (id.contains(q)) score += 24;
            if (fieldPath.contains(q)) score += 20;
            if (aliases.contains(q)) score += 18;
            if (errors.contains(q)) score += 36;
            if (title.contains(q)) score += 16;
            if (summary.contains(q)) score += 7;
            if (componentsMatch(tokens, id, fieldPath, fieldName, title, summary, body, aliases, errors, owner, scope)) score += 12;
            if (consequences.contains(q)) score += 4;
            if (limits.contains(q)) score += 3;
            if (body.contains(q)) score += 3;
        }
        // 中文自然语言兜底：整段查询找不到时，用 CJK bigram 命中数做弱匹配，至少命中 2 个 bigram 才计入
        String haystack = String.join(" ", id, fieldPath, fieldName, title, summary, body, aliases,
                errors, owner, scope, consequences, limits);
        int tokenScore = 0;
        int matchedTokens = 0;
        for (String token : tokens) {
            if (token.isBlank()) continue;
            if (haystack.contains(token)) {
                tokenScore += 6;
                matchedTokens++;
                continue;
            }
            List<String> grams = cjkBigrams(token);
            if (!grams.isEmpty()) {
                long hits = grams.stream().filter(haystack::contains).count();
                if (hits >= Math.min(2, grams.size())) {
                    tokenScore += (int) Math.min(18, hits * 3);
                    matchedTokens++;
                }
            }
        }
        if (matchedTokens > 0) {
            score += tokenScore;
            if (tokens.size() > 1 && matchedTokens == tokens.size()) score += 8;
        }
        return score;
    }

    private static List<String> cjkBigrams(String token) {
        List<String> grams = new ArrayList<>();
        int prev = -1;
        for (int i = 0; i < token.length(); ) {
            int cp = token.codePointAt(i);
            i += Character.charCount(cp);
            if (Character.UnicodeScript.of(cp) != Character.UnicodeScript.HAN) {
                prev = -1;
                continue;
            }
            if (prev >= 0) {
                String gram = new String(Character.toChars(prev)) + new String(Character.toChars(cp));
                if (!grams.contains(gram)) grams.add(gram);
            }
            prev = cp;
        }
        return grams;
    }

    private static boolean componentsMatch(List<String> tokens, String... fields) {
        if (tokens.size() <= 1) return false;
        String joined = String.join(" ", fields);
        for (String token : tokens) {
            if (!joined.contains(token)) return false;
        }
        return true;
    }

    private static List<String> tokenize(String q) {
        List<String> tokens = new ArrayList<>();
        for (String part : q.split("[\\s,;:/]+")) {
            String t = part.trim();
            if (!t.isEmpty()) tokens.add(t);
        }
        return tokens;
    }

    private static String joinLists(LocalizedLines lines) {
        StringBuilder sb = new StringBuilder();
        lines.zhCn().forEach(v -> sb.append(v).append(' '));
        lines.en().forEach(v -> sb.append(v).append(' '));
        return sb.toString();
    }

    private static String lower(String s) {
        return s == null ? "" : s.toLowerCase(Locale.ROOT);
    }

    private void addFieldKeys(HandbookEntry entry) {
        Set<String> keys = new LinkedHashSet<>();
        if (entry.id() != null) keys.add(entry.id().toLowerCase(Locale.ROOT));
        String path = entry.fieldPath();
        if (path != null) keys.add(path.toLowerCase(Locale.ROOT));
        if (entry.field() != null) keys.add(entry.field().toLowerCase(Locale.ROOT));
        for (String alias : entry.aliases()) {
            if (alias != null && !alias.isBlank()) keys.add(alias.trim().toLowerCase(Locale.ROOT));
        }
        for (String key : keys) fieldByKey.computeIfAbsent(key, k -> new ArrayList<>()).add(entry);
    }

    private static List<String> splitCsv(String raw) {
        if (raw == null || raw.isBlank()) return List.of();
        LinkedHashSet<String> out = new LinkedHashSet<>();
        for (String part : raw.split(",")) {
            String p = part.trim();
            if (!p.isEmpty()) out.add(p);
        }
        return List.copyOf(out);
    }

    private record Scored(HandbookEntry entry, int score, int order) {}
}
