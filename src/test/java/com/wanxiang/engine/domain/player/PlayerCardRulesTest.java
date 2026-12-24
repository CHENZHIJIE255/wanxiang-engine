package com.wanxiang.engine.domain.player;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class PlayerCardRulesTest {

    @Test
    void derivesCoverPublicNameAndExplicitPublicName() {
        assertEquals("安娜", PlayerCardRules.coverBaseName(" 安娜（记者） "));
        assertEquals("安娜", PlayerCardRules.coverPublicName("林岚", "安娜（记者）"));
        assertEquals("林岚", PlayerCardRules.coverPublicName("林岚", "（记者）"));
        assertEquals("林岚", PlayerCardRules.coverPublicName("林岚", "   "));
        assertEquals("露西", PlayerCardRules.publicName(" 露西 ", "林岚", "安娜"));
        assertEquals("安娜", PlayerCardRules.publicName(" ", "林岚", "安娜"));
    }

    @Test
    void buildsAliasesFromExplicitOrDerivedValues() {
        assertEquals(List.of("别名一", "别名二"), PlayerCardRules.aliases("林岚", "安娜（记者）", List.of("别名一", " ", "别名二")));
        assertEquals(List.of("林岚", "安娜（记者）", "安娜"), PlayerCardRules.aliases("林岚", "安娜（记者）", List.of()));
        assertEquals(List.of("林岚"), PlayerCardRules.aliases("林岚", "", null));
    }

    @Test
    void personaRulesFallbackAndRename() {
        assertEquals("# 林岚\n\n记者\n", PlayerCardRules.defaultPersona("林岚", "记者"));
        String existing = PlayerCardRules.personaForExisting("", "旧名 的背景", "新名", "旧名", "侦探");
        assertEquals("新名 的背景", existing);
        assertEquals("# 新名\n\n侦探\n", PlayerCardRules.personaForExisting(" ", "", "新名", "旧名", "侦探"));
        assertEquals("请求里的新名", PlayerCardRules.personaForExisting("请求里的旧名", "ignored", "新名", "旧名", "侦探"));
    }

    @Test
    void joinsSecretTextsOnePerLine() {
        assertEquals("- 秘密一\n- 秘密二\n", PlayerCardRules.joinedSecrets(List.of(
                Map.of("text", "秘密一"), Map.of("text", "秘密二"))));
        assertEquals("", PlayerCardRules.joinedSecrets(null));
    }
}
