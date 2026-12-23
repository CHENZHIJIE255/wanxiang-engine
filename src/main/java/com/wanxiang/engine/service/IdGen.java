package com.wanxiang.engine.service;

import org.springframework.stereotype.Component;

import java.security.SecureRandom;

/**
 * 随机 ID 生成器。
 * 格式：类型前缀_8位随机字符，如 c_7f3a9k2m。
 * 前缀只用于区分类型，不含任何含义；名字另存。
 */
@Component
public class IdGen {

    private static final String ALPHABET = "0123456789abcdefghjkmnpqrstvwxyz";
    private final SecureRandom rnd = new SecureRandom();

    public String next(String prefix) {
        StringBuilder sb = new StringBuilder(prefix).append('_');
        for (int i = 0; i < 8; i++) {
            sb.append(ALPHABET.charAt(rnd.nextInt(ALPHABET.length())));
        }
        return sb.toString();
    }
}
