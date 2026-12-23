package com.wanxiang.engine.support;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

@TestConfiguration
public class TestLlmConfig {

    @Bean
    @Primary
    public ScriptedLlm scriptedLlm(ObjectMapper om) {
        return new ScriptedLlm(om);
    }
}
