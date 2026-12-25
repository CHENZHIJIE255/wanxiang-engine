package com.wanxiang.engine.handbook;

import java.util.List;

/**
 * 引擎百科词条的密封类型：字段 / 概念与规则 / 校验错误三类各自只允许有效字段组合，
 * 避免一个巨大 record 携带大量 null。所有文本通过 LocalizedText / LocalizedLines 表达。
 */
public sealed interface HandbookEntry permits HandbookEntry.FieldEntry, HandbookEntry.ConceptEntry, HandbookEntry.ErrorEntry {

    String id();

    String category();

    LocalizedText title();

    LocalizedText summary();

    LocalizedText body();

    LocalizedLines limits();

    LocalizedLines consequences();

    List<String> related();

    List<String> aliases();

    List<String> audience();

    default String title(String locale) {
        return title().get(locale);
    }

    default String summary(String locale) {
        return summary().get(locale);
    }

    default String body(String locale) {
        return body().get(locale);
    }

    default List<String> limits(String locale) {
        return limits().get(locale);
    }

    default List<String> consequences(String locale) {
        return consequences().get(locale);
    }

    default List<String> errorCodes() {
        return List.of();
    }

    default String owner() {
        return null;
    }

    default String field() {
        return null;
    }

    default String fieldPath() {
        if (owner() == null || owner().isBlank() || field() == null || field().isBlank()) return null;
        return owner() + "." + field();
    }

    default String scope() {
        return null;
    }

    default String writeStage() {
        return null;
    }

    default String type() {
        return null;
    }

    default Requirement requirement() {
        return Requirement.OPTIONAL;
    }

    default List<String> allowedValues() {
        return List.of();
    }

    default String severity() {
        return null;
    }

    default boolean isField() {
        return this instanceof FieldEntry;
    }

    record FieldEntry(
            String id,
            String owner,
            String field,
            String scope,
            String writeStage,
            String type,
            Requirement requirement,
            List<String> allowedValues,
            LocalizedText summary,
            LocalizedText body,
            LocalizedLines limits,
            LocalizedLines consequences,
            List<String> related,
            List<String> errorCodes,
            List<String> aliases,
            List<String> audience
    ) implements HandbookEntry {
        public FieldEntry {
            allowedValues = allowedValues == null ? List.of() : List.copyOf(allowedValues);
            summary = summary == null ? LocalizedText.empty() : summary;
            body = body == null ? LocalizedText.empty() : body;
            limits = limits == null ? LocalizedLines.empty() : limits;
            consequences = consequences == null ? LocalizedLines.empty() : consequences;
            related = related == null ? List.of() : List.copyOf(related);
            errorCodes = errorCodes == null ? List.of() : List.copyOf(errorCodes);
            aliases = aliases == null ? List.of() : List.copyOf(aliases);
            audience = audience == null ? List.of() : List.copyOf(audience);
        }

        @Override
        public String category() {
            return "field";
        }

        @Override
        public LocalizedText title() {
            return new LocalizedText(field, field);
        }
    }

    record ConceptEntry(
            String id,
            String category,
            LocalizedText title,
            LocalizedText summary,
            LocalizedText body,
            LocalizedLines limits,
            LocalizedLines consequences,
            List<String> related,
            List<String> errorCodes,
            List<String> aliases,
            List<String> audience
    ) implements HandbookEntry {
        public ConceptEntry {
            title = title == null ? LocalizedText.empty() : title;
            summary = summary == null ? LocalizedText.empty() : summary;
            body = body == null ? LocalizedText.empty() : body;
            limits = limits == null ? LocalizedLines.empty() : limits;
            consequences = consequences == null ? LocalizedLines.empty() : consequences;
            related = related == null ? List.of() : List.copyOf(related);
            errorCodes = errorCodes == null ? List.of() : List.copyOf(errorCodes);
            aliases = aliases == null ? List.of() : List.copyOf(aliases);
            audience = audience == null ? List.of() : List.copyOf(audience);
        }
    }

    record ErrorEntry(
            String code,
            String severity,
            LocalizedText summary,
            LocalizedText body,
            List<String> related,
            List<String> aliases,
            List<String> audience
    ) implements HandbookEntry {
        public ErrorEntry {
            summary = summary == null ? LocalizedText.empty() : summary;
            body = body == null ? LocalizedText.empty() : body;
            related = related == null ? List.of() : List.copyOf(related);
            aliases = aliases == null ? List.of() : List.copyOf(aliases);
            audience = audience == null ? List.of() : List.copyOf(audience);
        }

        @Override
        public String id() {
            return "errors." + code;
        }

        @Override
        public String category() {
            return "error";
        }

        @Override
        public LocalizedText title() {
            return new LocalizedText(code, code);
        }

        @Override
        public LocalizedLines limits() {
            return LocalizedLines.empty();
        }

        @Override
        public LocalizedLines consequences() {
            return LocalizedLines.empty();
        }
    }
}
