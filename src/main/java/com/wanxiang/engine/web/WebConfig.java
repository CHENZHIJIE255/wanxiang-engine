package com.wanxiang.engine.web;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.net.URI;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * CORS 策略：默认仅允许同源访问（不注册任何 CORS 映射）。
 * 本地应用无鉴权，禁止默认开放 *；如确需跨域（例如本地 Vite 开发端口），通过 wanxiang.web.allowed-origins 显式配置精确 Origin 列表。
 */
@Configuration
public class WebConfig implements WebMvcConfigurer {

    private final String allowedOrigins;

    public WebConfig(@Value("${wanxiang.web.allowed-origins:}") String allowedOrigins) {
        this.allowedOrigins = allowedOrigins;
    }

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        List<String> origins = parseOrigins(allowedOrigins);
        if (origins.isEmpty()) return; // same-origin only: no CORS headers, no cross-origin credential exposure
        registry.addMapping("/api/**")
                .allowedOrigins(origins.toArray(String[]::new))
                .allowedMethods("GET", "POST", "DELETE", "OPTIONS")
                .allowedHeaders("*");
    }

    static List<String> parseOrigins(String raw) {
        if (raw == null || raw.isBlank()) return List.of();
        Set<String> origins = new LinkedHashSet<>();
        for (String part : raw.split(",")) {
            String origin = part.trim();
            if (origin.isEmpty()) continue;
            if (origin.contains("*")) {
                throw new IllegalArgumentException("Wildcard CORS origins are not allowed; configure explicit origins: " + origin);
            }
            URI uri;
            try {
                uri = URI.create(origin);
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException("Invalid CORS origin: " + origin, e);
            }
            String scheme = uri.getScheme();
            boolean http = "http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme);
            boolean pathless = uri.getRawPath() == null || uri.getRawPath().isEmpty() || "/".equals(uri.getRawPath());
            if (!http || uri.getHost() == null || uri.getHost().isBlank() || !pathless
                    || uri.getRawQuery() != null || uri.getRawFragment() != null || uri.getRawUserInfo() != null) {
                throw new IllegalArgumentException("Invalid CORS origin (expected exact http(s)://host[:port]): " + origin);
            }
            origins.add(origin.endsWith("/") ? origin.substring(0, origin.length() - 1) : origin);
        }
        return new ArrayList<>(origins);
    }
}
