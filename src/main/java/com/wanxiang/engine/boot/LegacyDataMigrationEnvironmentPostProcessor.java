package com.wanxiang.engine.boot;

import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;

import java.nio.file.Path;

/** 在数据源初始化前检测并迁移旧版 data/lingdi.mv.db，避免改名后用户存档“消失”。 */
public class LegacyDataMigrationEnvironmentPostProcessor implements EnvironmentPostProcessor, Ordered {

    private static final Log log = LogFactory.getLog(LegacyDataMigrationEnvironmentPostProcessor.class);

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        if (!Boolean.parseBoolean(environment.getProperty("wanxiang.migrate-legacy-data", "true"))) return;
        String url = environment.getProperty("spring.datasource.url");
        Path dbPath = h2FilePath(url);
        if (dbPath == null) return;
        try {
            Path migrated = LegacyDataMigration.migrateIfNeeded(dbPath);
            if (migrated != null) {
                log.info("Detected legacy H2 database " + LegacyDataMigration.legacyFilePath(dbPath)
                        + "; copied to " + migrated + " (legacy file kept as backup)");
            }
        } catch (Exception e) {
            throw new IllegalStateException("Failed to migrate legacy H2 database " + LegacyDataMigration.legacyFilePath(dbPath)
                    + " to " + dbPath + ".mv.db: " + e.getMessage(), e);
        }
    }

    @Override
    public int getOrder() {
        return Ordered.LOWEST_PRECEDENCE;
    }

    static Path h2FilePath(String url) {
        if (url == null) return null;
        String prefix = "jdbc:h2:file:";
        if (!url.startsWith(prefix)) return null;
        String raw = url.substring(prefix.length());
        int semi = raw.indexOf(';');
        if (semi >= 0) raw = raw.substring(0, semi);
        if (raw.isBlank()) return null;
        if (raw.startsWith("~")) raw = System.getProperty("user.home") + raw.substring(1);
        return Path.of(raw).toAbsolutePath().normalize();
    }
}
