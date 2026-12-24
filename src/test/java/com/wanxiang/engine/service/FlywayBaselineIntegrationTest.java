package com.wanxiang.engine.service;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.output.MigrateResult;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class FlywayBaselineIntegrationTest {

    @Test
    void baselinesExistingSchemaWithoutLosingData() throws Exception {
        String db = "legacy_" + UUID.randomUUID().toString().replace("-", "");
        String url = "jdbc:h2:mem:" + db + ";DB_CLOSE_DELAY=-1;NON_KEYWORDS=DAY,HOUR,MINUTE";
        String sql = Files.readString(Path.of("src/main/resources/db/migration/V1__baseline_schema.sql"), StandardCharsets.UTF_8);
        try (Connection conn = DriverManager.getConnection(url, "sa", ""); Statement st = conn.createStatement()) {
            for (String stmt : sql.split(";")) {
                if (!stmt.isBlank()) st.execute(stmt);
            }
            st.execute("insert into save_states (slot, day, hour, minute, version, data) values ('slot1', 3, 12, 30, 0, '{}')");
        }

        Flyway flyway = Flyway.configure()
                .dataSource(url, "sa", "")
                .locations("classpath:db/migration")
                .baselineOnMigrate(true)
                .baselineVersion("1")
                .validateOnMigrate(true)
                .load();
        MigrateResult result = flyway.migrate();
        assertEquals(3, result.migrationsExecuted, "已有旧库应只建立 baseline v1 并执行后续 V2/V3/V4 迁移");
        assertNotNull(flyway.info().current());
        assertEquals("4", flyway.info().current().getVersion().getVersion());
        assertEquals(4, flyway.info().applied().length);

        try (Connection conn = DriverManager.getConnection(url, "sa", "")) {
            try (Statement st = conn.createStatement();
                 ResultSet rs = st.executeQuery("select day, hour, minute from save_states where slot='slot1'")) {
                assertTrue(rs.next());
                assertEquals(3, rs.getInt("day"));
                assertEquals(12, rs.getInt("hour"));
                assertEquals(30, rs.getInt("minute"));
            }
            String longTruth = "真相".repeat(360);
            try (PreparedStatement ps = conn.prepareStatement(
                    "insert into arcs (window_from_hour, window_to_hour, status, id, title, cause, truth, data, kind) "
                            + "values (0, 48, 'ACTIVE', 'a_long', 'long arc', 'cause', ?, '{}', 'MAIN')")) {
                ps.setString(1, longTruth);
                ps.executeUpdate();
            }
            try (Statement st = conn.createStatement();
                 ResultSet rs = st.executeQuery("select length(truth) from arcs where id='a_long'")) {
                assertTrue(rs.next());
                assertEquals(longTruth.length(), rs.getInt(1), "V2 迁移后 arc.truth 应支持超过 512 字的长文本");
            }
            Set<String> expectedIndexes = Set.of("IDX_EA_EVENT", "IDX_TB_OWNER_FIELD", "IDX_OK_ORG_CLEARANCE",
                "UX_ACTOR_TEMPLATES", "IDX_ARC_STATUS", "IDX_THREAD_STATUS");
            Set<String> foundIndexes = new HashSet<>();
            try (Statement st = conn.createStatement();
                 ResultSet rs = st.executeQuery("select index_name from information_schema.indexes "
                         + "where index_name in ('IDX_EA_EVENT','IDX_TB_OWNER_FIELD','IDX_OK_ORG_CLEARANCE',"
                         + "'UX_ACTOR_TEMPLATES','IDX_ARC_STATUS','IDX_THREAD_STATUS')")) {
                while (rs.next()) foundIndexes.add(rs.getString(1));
            }
            assertEquals(expectedIndexes, foundIndexes, "V3/V4 迁移应补齐查询索引与约束");
        }
    }
}
