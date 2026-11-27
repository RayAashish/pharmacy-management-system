package com.raysi.pharmaflow.tenant.model;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import org.jspecify.annotations.Nullable;

public enum PaperSize {
    MM_80("80MM"),
    MM_58("58MM"),
    A4("A4");

    private final String code;

    PaperSize(String code) {
        this.code = code;
    }

    @JsonValue
    public String getCode() {
        return code;
    }

    @JsonCreator
    public static PaperSize fromCode(String value) {
        for (PaperSize size : values()) {
            if (size.code.equalsIgnoreCase(value) || size.name().equalsIgnoreCase(value)) {
                return size;
            }
        }
        throw new IllegalArgumentException("Unsupported receipt paper size: " + value);
    }

    @Converter(autoApply = true)
    public static class JpaConverter implements AttributeConverter<PaperSize, String> {
        @Override
        public String convertToDatabaseColumn(PaperSize attribute) {
            return attribute == null ? MM_80.code : attribute.code;
        }

        @Override
        public PaperSize convertToEntityAttribute(String dbData) {
            return dbData == null ? MM_80 : fromCode(dbData);
        }
    }

    @Converter
    public static class NullableJpaConverter implements AttributeConverter<@Nullable PaperSize, @Nullable String> {
        @Override
        public @Nullable String convertToDatabaseColumn(@Nullable PaperSize attribute) {
            return attribute == null ? null : attribute.code;
        }

        @Override
        public @Nullable PaperSize convertToEntityAttribute(@Nullable String dbData) {
            return dbData == null || dbData.isBlank() ? null : fromCode(dbData);
        }
    }
}
