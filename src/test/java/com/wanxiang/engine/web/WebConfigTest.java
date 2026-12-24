package com.wanxiang.engine.web;

import org.junit.jupiter.api.Test;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class WebConfigTest {

    private static final class ExposedCorsRegistry extends CorsRegistry {
        Map<String, CorsConfiguration> configurations() {
            return getCorsConfigurations();
        }
    }

    @Test
    void defaultConfigRegistersNoCorsMapping() {
        ExposedCorsRegistry registry = new ExposedCorsRegistry();
        new WebConfig("").addCorsMappings(registry);
        assertTrue(registry.configurations().isEmpty(),
                "default local deployment must stay same-origin only");
    }

    @Test
    void explicitOriginsAreAllowedForApiOnly() {
        ExposedCorsRegistry registry = new ExposedCorsRegistry();
        new WebConfig(" http://localhost:5173, https://example.test ").addCorsMappings(registry);
        Map<String, CorsConfiguration> configurations = registry.configurations();
        assertEquals(1, configurations.size());
        CorsConfiguration config = configurations.get("/api/**");
        assertNotNull(config);
        assertEquals(List.of("http://localhost:5173", "https://example.test"), config.getAllowedOrigins());
        assertTrue(config.getAllowedMethods().containsAll(List.of("GET", "POST", "DELETE", "OPTIONS")));
    }

    @Test
    void wildcardAndMalformedOriginsAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> WebConfig.parseOrigins("*"));
        assertThrows(IllegalArgumentException.class, () -> WebConfig.parseOrigins("http://localhost:*"));
        assertThrows(IllegalArgumentException.class, () -> WebConfig.parseOrigins("ftp://example.test"));
        assertThrows(IllegalArgumentException.class, () -> WebConfig.parseOrigins("http://example.test/path"));
        assertTrue(WebConfig.parseOrigins("  ").isEmpty());
    }
}
