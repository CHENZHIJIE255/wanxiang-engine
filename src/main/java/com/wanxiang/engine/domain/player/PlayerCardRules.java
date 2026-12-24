package com.wanxiang.engine.domain.player;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 主角卡纯规则：封面化名、别名、默认背景与秘密文本拼装。
 * 不依赖 Spring / Jackson / 存储，便于单测并在服务与 override 写入器间复用。
 */
public final class PlayerCardRules {

    private PlayerCardRules() {}

    /** 去掉封面名里的括号备注（如“安娜（记者）” → “安娜”）。 */
    public static String coverBaseName(String coverName) {
        if (coverName == null) return "";
        return coverName.replaceAll("[（(].*$", "").trim();
    }

    /** 公开称呼：优先封面名的括号前部分，空白时回退到角色名。 */
    public static String coverPublicName(String name, String coverName) {
        String base = coverBaseName(coverName);
        if (!base.isBlank()) return base;
        return name == null ? "" : name.trim();
    }

    /** 显式 publicName 优先，否则按封面名规则推导。 */
    public static String publicName(String requested, String name, String coverName) {
        if (requested != null && !requested.isBlank()) return requested.trim();
        return coverPublicName(name, coverName);
    }

    /** 显式别名优先；否则由角色名、封面名与封面名括号前部分按顺序去重生成。 */
    public static List<String> aliases(String name, String coverName, List<String> explicitAliases) {
        Set<String> out = new LinkedHashSet<>();
        if (explicitAliases != null) {
            for (String alias : explicitAliases) {
                if (alias != null && !alias.isBlank()) out.add(alias.trim());
            }
        }
        if (!out.isEmpty()) return new ArrayList<>(out);
        if (name != null && !name.isBlank()) out.add(name.trim());
        if (coverName != null && !coverName.isBlank()) {
            out.add(coverName.trim());
            String base = coverBaseName(coverName);
            if (!base.isBlank()) out.add(base);
        }
        return new ArrayList<>(out);
    }

    public static String defaultPersona(String name, String role) {
        return "# " + (name == null ? "" : name) + "\n\n" + (role == null ? "" : role) + "\n";
    }

    /** 修改已有主角卡：请求 persona 优先，其次旧文本块，缺失则生成默认模板；改名时同步替换旧名。 */
    public static String personaForExisting(String requested, String oldPersona, String name, String oldName, String role) {
        String persona = requested == null ? "" : requested;
        if (persona.isBlank()) persona = oldPersona == null ? "" : oldPersona;
        if (persona.isBlank()) persona = defaultPersona(name, role);
        if (oldName != null && !oldName.isBlank() && !oldName.equals(name)) persona = persona.replace(oldName, name);
        return persona;
    }

    /** 秘密文本块统一渲染：每条秘密一行 "- 内容"。 */
    public static String joinedSecrets(List<java.util.Map<String, Object>> secrets) {
        StringBuilder sb = new StringBuilder();
        if (secrets == null) return "";
        for (java.util.Map<String, Object> secret : secrets) {
            sb.append("- ").append(secret.get("text")).append("\n");
        }
        return sb.toString();
    }
}
