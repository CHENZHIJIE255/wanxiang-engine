package com.wanxiang.engine.adapter.persistence;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

/** Map<String,Object> <-> JSON 字符串，给 JPA 的 @Convert 用 */
@Converter
public class JsonMapConverter implements AttributeConverter<Map<String, Object>, String> {

    private static final ObjectMapper OM = new ObjectMapper();

    @Override
    public String convertToDatabaseColumn(Map<String, Object> attr) {
        try {
            return OM.writeValueAsString(attr == null ? new HashMap<>() : attr);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("JSON serialization failed", e);
        }
    }

    @Override
    public Map<String, Object> convertToEntityAttribute(String db) {
        if (db == null || db.isBlank()) return new HashMap<>();
        try {
            return OM.readValue(db, new TypeReference<>() {});
        } catch (IOException e) {
            throw new IllegalStateException("JSON deserialization failed", e);
        }
    }
}
