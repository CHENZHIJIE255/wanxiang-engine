package com.wanxiang.engine.entity;

import com.wanxiang.engine.convert.JsonMapConverter;
import jakarta.persistence.*;
import lombok.*;

import java.util.HashMap;
import java.util.Map;

/** 模板基类：commonKnowledge / worldview / values / constraints / needs */
@Entity
@Table(name = "templates")
@Getter @Setter @Builder @NoArgsConstructor @AllArgsConstructor
public class Template {

    @Id
    @Column(length = 16)
    private String id;

    @Column(nullable = false, length = 64)
    private String name;

    @Convert(converter = JsonMapConverter.class)
    @Column(columnDefinition = "CLOB")
    @Builder.Default
    private Map<String, Object> data = new HashMap<>();
}
