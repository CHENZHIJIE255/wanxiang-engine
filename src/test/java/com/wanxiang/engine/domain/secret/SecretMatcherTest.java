package com.wanxiang.engine.domain.secret;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class SecretMatcherTest {

    @Test
    void normalizesWidthCasePunctuationAndZeroWidthCharacters() {
        assertEquals("ab中文", SecretMatcher.normalize("Ａ B-中\u200B文!"));
        assertEquals("", SecretMatcher.normalize(null));
        assertEquals("", SecretMatcher.normalize(" -_!? "));
    }

    @Test
    void findsKeywordAndSecretTextHitsWithNormalizedFallback() {
        Map<String, Object> secret = new LinkedHashMap<>();
        secret.put("keywords", List.of("卧底", " "));
        secret.put("text", "毒贩其实是警察本人");

        assertEquals(List.of("卧底"), SecretMatcher.keywordsOf(secret));
        assertEquals("毒贩其实是警察本人", SecretMatcher.secretTextOf(secret));
        assertEquals("卧底", SecretMatcher.findHit("他是卧 底", secret));
        assertEquals("原文", SecretMatcher.findHit("毒贩其实是警察本人", secret));
        assertNull(SecretMatcher.findHit("今天天气不错", secret));
        assertNull(SecretMatcher.findHit("", secret));
    }

    @Test
    void matchedSecretIdsAreOrderedDeduplicatedAndIgnoreBlankIds() {
        Map<String, Object> first = Map.of("id", "s1", "keywords", List.of("警察"));
        Map<String, Object> noId = Map.of("keywords", List.of("警察"));
        Map<String, Object> second = Map.of("id", "s2", "text", "这是一段超过八个字的隐藏原文");
        Map<String, Object> clean = Map.of("id", "s3", "keywords", List.of("无关词"));

        var ids = SecretMatcher.matchedSecretIds("他是警 察，而且知道这是一段超过八个字的隐藏原文",
                List.of(first, noId, second, clean));

        assertEquals(List.of("s1", "s2"), List.copyOf(ids));
    }

    @Test
    void replacesExactAndSplitVariantTerms() {
        assertEquals("他是X", SecretMatcher.replaceTermVariants("他是警 察", "警察", "X"));
        assertEquals("他是X", SecretMatcher.replaceTermVariants("他是警察", "警察", "X"));
        assertEquals("已是公开名字", SecretMatcher.replaceTermVariants("已是秘密名字", "秘密", "公开"));
        assertEquals("abc", SecretMatcher.replaceTermVariants("abc", "", "X"));
        assertNull(SecretMatcher.replaceTermVariants(null, "秘密", "X"));
    }
}
